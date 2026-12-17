package com.factory.central.logbook.service.evidence;

import com.factory.central.logbook.LogbookProperties;
import com.factory.central.logbook.persistence.LogbookEvidenceReviewJdbcRepository;
import com.factory.central.logbook.service.evidence.LogbookEvidenceVisionClient.VisionReadingContext;
import com.factory.central.logbook.service.evidence.LogbookEvidenceVisionClient.VisionReadingVerdict;
import com.factory.central.logbook.web.dto.LogbookReadingDtos.EvidenceReviewView;
import jakarta.annotation.PreDestroy;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class LogbookEvidenceReviewWorker {

    public static final String ISSUES_UNAVAILABLE = "Evidence check could not be completed";
    public static final String ISSUES_SKIPPED = "Evidence check was skipped";

    private static final Logger log = LoggerFactory.getLogger(LogbookEvidenceReviewWorker.class);

    private final LogbookEvidenceVisionClient visionClient;
    private final LogbookEvidenceReviewJdbcRepository reviewRepository;
    private final LogbookProperties properties;
    private final TransactionTemplate transactionTemplate;
    private final Clock clock;
    private final ThreadPoolExecutor executor;

    public LogbookEvidenceReviewWorker(
            LogbookEvidenceVisionClient visionClient,
            LogbookEvidenceReviewJdbcRepository reviewRepository,
            LogbookProperties properties,
            TransactionTemplate transactionTemplate,
            Clock clock) {
        this.visionClient = visionClient;
        this.reviewRepository = reviewRepository;
        this.properties = properties;
        this.transactionTemplate = transactionTemplate;
        this.clock = clock;
        this.executor = new ThreadPoolExecutor(
                1, 1, 0L, TimeUnit.MILLISECONDS, new LinkedBlockingQueue<>(32), r -> {
                    Thread t = new Thread(r, "logbook-evidence-review");
                    t.setDaemon(true);
                    return t;
                });
    }

    public record ReviewJob(String objectKey, List<VisionReadingContext> readings) {}

    /** @return reading IDs marked UNAVAILABLE due to a full queue */
    public Set<UUID> enqueueOrMarkSkipped(List<ReviewJob> jobs) {
        Set<UUID> skipped = new HashSet<>();
        for (ReviewJob job : jobs) {
            try {
                executor.execute(() -> processJob(job));
            } catch (RejectedExecutionException ex) {
                for (VisionReadingContext ctx : job.readings()) {
                    skipped.add(ctx.readingId());
                    markUnavailable(ctx.readingId(), ISSUES_SKIPPED);
                }
            }
        }
        return skipped;
    }

    public void flushForTests() throws InterruptedException {
        executor.shutdown();
        if (!executor.awaitTermination(30, TimeUnit.SECONDS)) {
            throw new IllegalStateException("review worker did not finish");
        }
    }

    @PreDestroy
    void shutdown() {
        executor.shutdown();
    }

    private void processJob(ReviewJob job) {
        try {
            List<VisionReadingVerdict> verdicts = visionClient.reviewPhoto(job.objectKey(), job.readings());
            reconcile(job.readings(), verdicts);
        } catch (Throwable ex) {
            log.warn("Evidence review job failed for {}: {}", job.objectKey(), ex.getMessage());
            for (VisionReadingContext ctx : job.readings()) {
                markUnavailable(ctx.readingId(), ISSUES_UNAVAILABLE);
            }
        }
    }

    private void reconcile(List<VisionReadingContext> expected, List<VisionReadingVerdict> parsed) {
        Map<UUID, VisionReadingVerdict> byId = new HashMap<>();
        for (VisionReadingVerdict verdict : parsed) {
            byId.putIfAbsent(verdict.readingId(), verdict);
        }
        String modelId = properties.getEvidenceReview().getModelId();
        Instant reviewedAt = clock.instant();
        for (VisionReadingContext ctx : expected) {
            VisionReadingVerdict verdict = byId.get(ctx.readingId());
            if (verdict == null || !isValidVerdict(verdict)) {
                markUnavailable(ctx.readingId(), ISSUES_UNAVAILABLE);
                continue;
            }
            if ("OK".equalsIgnoreCase(verdict.verdict())) {
                updatePending(ctx.readingId(), "OK", null, modelId, reviewedAt);
            } else if ("NOT_OK".equalsIgnoreCase(verdict.verdict())) {
                String issues = sanitizeIssues(verdict.issues());
                if (issues == null) {
                    markUnavailable(ctx.readingId(), ISSUES_UNAVAILABLE);
                } else {
                    updatePending(ctx.readingId(), "NOT_OK", issues, modelId, reviewedAt);
                }
            } else {
                markUnavailable(ctx.readingId(), ISSUES_UNAVAILABLE);
            }
        }
    }

    private static boolean isValidVerdict(VisionReadingVerdict verdict) {
        return verdict.verdict() != null
                && ("OK".equalsIgnoreCase(verdict.verdict()) || "NOT_OK".equalsIgnoreCase(verdict.verdict()));
    }

    private void markUnavailable(UUID readingId, String issues) {
        updatePending(readingId, "UNAVAILABLE", sanitizeIssues(issues), null, clock.instant());
    }

    private void updatePending(
            UUID readingId, String verdict, String issues, String modelId, Instant reviewedAt) {
        transactionTemplate.executeWithoutResult(
                status -> reviewRepository.updatePending(readingId, verdict, issues, modelId, reviewedAt));
    }

    static String sanitizeIssues(String raw) {
        if (raw == null) {
            return null;
        }
        String cleaned = raw.replaceAll("[\\p{Cntrl}]", " ").trim();
        if (cleaned.length() > 500) {
            return cleaned.substring(0, 500);
        }
        return cleaned.isEmpty() ? null : cleaned;
    }

    public static EvidenceReviewView skippedView() {
        return new EvidenceReviewView("UNAVAILABLE", ISSUES_SKIPPED);
    }

    public static EvidenceReviewView pendingView() {
        return new EvidenceReviewView("PENDING", null);
    }

    public static EvidenceReviewView unavailableView() {
        return new EvidenceReviewView("UNAVAILABLE", ISSUES_UNAVAILABLE);
    }
}