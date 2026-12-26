package com.factory.central.shiftreport;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.factory.central.registry.RegistryLivenessService;
import com.factory.central.registry.RegistryScopeLookup;
import com.factory.central.shiftreport.ShiftReportDtos.ShiftDeliveryResponse;
import com.factory.central.shiftreport.ShiftReportDtos.ShiftReportAiSummary;
import com.factory.central.shiftreport.ShiftReportDtos.ShiftReportDryRunResponse;
import com.factory.central.shiftreport.ShiftReportDtos.ShiftReportRunResponse;
import com.factory.central.shiftreport.ShiftReportDtos.ShiftReportSnapshot;
import com.factory.central.shiftreport.ShiftReportDtos.ShiftReportTriggerRequest;
import com.factory.central.shiftreport.ShiftReportWindowCalculator.Window;
import com.factory.central.shiftreport.llm.ShiftReportLlmService;
import com.factory.central.shiftreport.llm.ShiftReportLlmService.LlmOutcome;
import com.factory.central.shiftreport.mail.ShiftReportMailSender;
import com.factory.central.shiftreport.persistence.ShiftReportJdbcRepository;
import com.factory.central.shiftreport.persistence.ShiftReportJdbcRepository.RecipientRow;
import com.factory.central.shiftreport.persistence.ShiftReportJdbcRepository.RunRow;
import com.factory.central.shiftreport.persistence.ShiftReportJdbcRepository.ScheduleRow;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class ShiftReportExecutionService {

    private static final Logger log = LoggerFactory.getLogger(ShiftReportExecutionService.class);

    private final ShiftReportJdbcRepository repository;
    private final RegistryScopeLookup registryScopeLookup;
    private final RegistryLivenessService livenessService;
    private final ShiftReportWindowCalculator windowCalculator;
    private final ShiftReportAggregator aggregator;
    private final ShiftReportLlmService llmService;
    private final ShiftReportProperties properties;
    private final ShiftReportIdGenerator idGenerator;
    private final ObjectMapper objectMapper;
    private final TransactionTemplate writeTx;
    private final java.time.Clock clock;
    private final ShiftReportMailSender mailSender;

    public ShiftReportExecutionService(
            ShiftReportJdbcRepository repository,
            RegistryScopeLookup registryScopeLookup,
            RegistryLivenessService livenessService,
            ShiftReportWindowCalculator windowCalculator,
            ShiftReportAggregator aggregator,
            ShiftReportLlmService llmService,
            ShiftReportProperties properties,
            ShiftReportIdGenerator idGenerator,
            ObjectMapper objectMapper,
            PlatformTransactionManager transactionManager,
            java.time.Clock clock) {
        this.repository = repository;
        this.registryScopeLookup = registryScopeLookup;
        this.livenessService = livenessService;
        this.windowCalculator = windowCalculator;
        this.aggregator = aggregator;
        this.llmService = llmService;
        this.properties = properties;
        this.idGenerator = idGenerator;
        this.objectMapper = objectMapper;
        this.writeTx = new TransactionTemplate(transactionManager);
        this.clock = clock;
        this.mailSender = new ShiftReportMailSender(properties);
    }

    public ShiftReportDryRunResponse dryRun(UUID scheduleId, ShiftReportTriggerRequest trigger) {
        ScheduleRow schedule = requireSchedule(scheduleId);
        String tz = resolveTimezone(schedule.siteId());
        ZoneId zone = aggregator.requireZone(tz);
        assertScopeLive(schedule);
        Window window = resolveWindow(schedule, zone, trigger);
        ShiftReportSnapshot snapshot = aggregator.aggregate(schedule.siteId(), schedule.lineId(), tz, window.start(), window.end());
        LlmOutcome llm = summarize(schedule, snapshot);
        return new ShiftReportDryRunResponse(
                window.start(),
                window.end(),
                tz,
                llm.aiStatus(),
                llm.aiErrorCode(),
                snapshot,
                llm.summary());
    }

    public ShiftReportRunResponse runManual(UUID scheduleId, ShiftReportTriggerRequest trigger) {
        ScheduleRow schedule = requireSchedule(scheduleId);
        if (repository.countEnabledRecipients(scheduleId) < 1) {
            throw new ShiftReportException(
                    ShiftReportErrorCode.SHIFT_NO_ENABLED_RECIPIENTS,
                    "No enabled recipients",
                    HttpStatus.UNPROCESSABLE_ENTITY);
        }
        ShiftReportRunResponse response = execute(schedule, trigger, false, true);
        if (response == null) {
            throw claimedConflict();
        }
        return response;
    }

    public void sweepSchedule(ScheduleRow schedule) {
        if (!schedule.enabled() || repository.countEnabledRecipients(schedule.id()) < 1) {
            return;
        }
        if (!livenessService.isLineLive(schedule.siteId(), schedule.lineId())) {
            return;
        }
        try {
            aggregator.requireZone(resolveTimezone(schedule.siteId()));
        } catch (ShiftReportException ex) {
            return;
        }
        try {
            execute(schedule, new ShiftReportTriggerRequest(null, null), true, false);
        } catch (Exception ex) {
            log.warn("Shift report sweep failed for schedule {}: {}", schedule.id(), ex.getMessage());
        }
    }

    private ShiftReportRunResponse execute(
            ScheduleRow schedule, ShiftReportTriggerRequest trigger, boolean sweeper, boolean failOnLeaseLoss) {
        String tz = resolveTimezone(schedule.siteId());
        ZoneId zone = aggregator.requireZone(tz);
        if (!sweeper) {
            assertScopeLive(schedule);
        }
        Window window = resolveWindow(schedule, zone, trigger);
        Instant now = clock.instant();
        RunRow run = claimOrLoad(schedule, window, now, sweeper, failOnLeaseLoss);
        if (run == null) {
            return null;
        }
        run = repository.findRun(run.id()).orElse(run);
        long epoch = run.claimEpoch();
        ShiftReportSnapshot snapshot;
        LlmOutcome llm;
        if (repository.hasFrozenSnapshot(run.id())) {
            snapshot = readSnapshotFromDb(run.id());
            llm = reloadLlmOutcome(run);
        } else {
            snapshot = aggregator.aggregate(schedule.siteId(), schedule.lineId(), tz, window.start(), window.end());
            llm = summarize(schedule, snapshot);
            JsonNode snap = objectMapper.valueToTree(snapshot);
            JsonNode aiJson = llm.raw();
            final long freezeEpoch = epoch;
            final UUID runId = run.id();
            int updated = writeTx.execute(status -> repository.freezeSnapshot(
                    runId,
                    freezeEpoch,
                    snap,
                    llm.aiStatus(),
                    llm.aiErrorCode(),
                    aiJson,
                    now.plusMillis(properties.getLeaseMs()),
                    now));
            if (updated == 0) {
                if (failOnLeaseLoss) {
                    throw claimedConflict();
                }
                return null;
            }
            run = repository.findRun(run.id()).orElse(run);
            epoch = run.claimEpoch();
        }
        dispatchRecipients(schedule, run, snapshot, llm, failOnLeaseLoss);
        RunRow finalRun = repository.findRun(run.id()).orElse(run);
        return toRunResponse(finalRun, repository.listDeliveries(run.id()), snapshot, llm.summary());
    }

    private void dispatchRecipients(
            ScheduleRow schedule, RunRow run, ShiftReportSnapshot snapshot, LlmOutcome llm, boolean failOnLeaseLoss) {
        List<RecipientRow> recipients = repository.listRecipients(schedule.id()).stream()
                .filter(RecipientRow::enabled)
                .toList();
        Instant now = clock.instant();
        long epoch = run.claimEpoch();
        String subject = "Shift report " + schedule.siteId() + "/" + schedule.lineId();
        String html = renderHtml(snapshot, llm);
        String text = "Shift report (see HTML)";
        for (RecipientRow recipient : recipients) {
            if (repository.hasSentDelivery(run.id(), recipient.email())) {
                continue;
            }
            int renewed = writeTx.execute(status -> repository.renewDispatchLease(
                    run.id(), epoch, recipient.email(), now.plusMillis(properties.getLeaseMs()), now));
            if (renewed == 0) {
                if (failOnLeaseLoss) {
                    throw claimedConflict();
                }
                return;
            }
            String outcome = "SMTP_FAILED";
            String detail = null;
            try {
                if (mailSender.configured()) {
                    mailSender.sendHtml(recipient.email(), subject, html, text);
                    outcome = "SENT";
                } else {
                    detail = "SMTP not configured";
                }
            } catch (Exception ex) {
                detail = ex.getMessage();
            }
            String finalOutcome = outcome;
            String finalDetail = detail;
            try {
                writeTx.execute(status -> {
                    repository.insertDelivery(
                            idGenerator.newId(),
                            run.id(),
                            epoch,
                            recipient.email(),
                            finalOutcome,
                            finalDetail,
                            clock.instant());
                    return null;
                });
            } catch (DataIntegrityViolationException ex) {
                var st = repository.readRunEpochStatus(run.id());
                if (st.isEmpty() || !"DISPATCHING".equals(st.get().status()) || st.get().claimEpoch() != epoch) {
                    if (failOnLeaseLoss) {
                        throw claimedConflict();
                    }
                    return;
                }
                log.warn("Duplicate SENT delivery for {} on run {}; continuing", recipient.email(), run.id());
            }
        }
        finalizeRun(run, recipients, failOnLeaseLoss);
    }

    private void finalizeRun(RunRow run, List<RecipientRow> enabledRecipients, boolean failOnLeaseLoss) {
        long sent = repository.countSentDeliveries(run.id());
        boolean allSent =
                sent >= 1 && enabledRecipients.stream().allMatch(r -> repository.hasSentDelivery(run.id(), r.email()));
        String status = allSent ? "SENT" : "FAILED";
        Instant now = clock.instant();
        long backoffMinutes = (long) Math.min(30, Math.pow(2, Math.min(run.claimEpoch() - 1, 10)) * 2);
        Instant backoff = now.plus(Duration.ofMinutes(backoffMinutes));
        int updated = writeTx.execute(st -> repository.finalizeRun(run.id(), run.claimEpoch(), status, backoff, now));
        if (updated == 0 && failOnLeaseLoss) {
            throw claimedConflict();
        }
    }

    private RunRow claimOrLoad(
            ScheduleRow schedule, Window window, Instant now, boolean sweeper, boolean failOnLeaseLoss) {
        Optional<RunRow> existing =
                repository.findRunByWindow(schedule.id(), window.start(), window.end());
        if (existing.isEmpty()) {
            RunRow insert = new RunRow(
                    idGenerator.newId(),
                    schedule.id(),
                    schedule.siteId(),
                    schedule.lineId(),
                    window.start(),
                    window.end(),
                    "CLAIMED",
                    1L,
                    "PENDING",
                    null,
                    now.plusMillis(properties.getLeaseMs()),
                    now,
                    now);
            if (!repository.tryInsertRun(insert)) {
                if (failOnLeaseLoss) {
                    throw claimedConflict();
                }
                return repository
                        .findRunByWindow(schedule.id(), window.start(), window.end())
                        .orElse(null);
            }
            return insert;
        }
        RunRow run = existing.get();
        if ("SENT".equals(run.status())) {
            if (failOnLeaseLoss) {
                throw claimedConflict();
            }
            return null;
        }
        if (("CLAIMED".equals(run.status()) || "DISPATCHING".equals(run.status()))
                && run.claimExpiresAt().isAfter(now)) {
            if (failOnLeaseLoss) {
                throw claimedConflict();
            }
            return null;
        }
        if ("FAILED".equals(run.status()) && run.claimExpiresAt().isAfter(now)) {
            return null;
        }
        Instant lease = now.plusMillis(properties.getLeaseMs());
        if (!repository.hasFrozenSnapshot(run.id())) {
            if (sweeper && run.claimEpoch() >= properties.getMaxAutoRetries()) {
                return null;
            }
            Optional<ShiftReportJdbcRepository.RunEpoch> reclaimed = writeTx.execute(
                    status -> repository.reclaimClaimedNullSnapshot(
                            run.id(), lease, now, sweeper, properties.getMaxAutoRetries()));
            if (reclaimed.isEmpty()) {
                if (failOnLeaseLoss) {
                    throw claimedConflict();
                }
                return null;
            }
            return repository.findRun(run.id()).orElse(run);
        }
        Optional<ShiftReportJdbcRepository.RunEpoch> reclaimed = writeTx.execute(status ->
                repository.reclaimDispatchingWithSnapshot(
                        run.id(), lease, now, sweeper, properties.getMaxAutoRetries()));
        if (reclaimed.isEmpty()) {
            if (failOnLeaseLoss) {
                throw claimedConflict();
            }
            return null;
        }
        return repository.findRun(run.id()).orElse(run);
    }

    private ShiftReportSnapshot readSnapshotFromDb(UUID runId) {
        JsonNode node = repository
                .readSnapshotJson(runId)
                .orElseThrow(() -> new IllegalStateException("Missing snapshot for run " + runId));
        return objectMapper.convertValue(node, ShiftReportSnapshot.class);
    }

    private LlmOutcome reloadLlmOutcome(RunRow run) {
        ShiftReportAiSummary summary = null;
        JsonNode raw = repository.readAiJson(run.id()).orElse(null);
        if (raw != null && !raw.isNull()) {
            try {
                summary = objectMapper.treeToValue(raw, ShiftReportAiSummary.class);
            } catch (Exception ex) {
                summary = null;
            }
        }
        return new LlmOutcome(run.aiStatus(), run.aiErrorCode(), summary, raw);
    }

    public ShiftReportDtos.ShiftReportRunResponse getRun(UUID runId) {
        RunRow run = repository.findRun(runId).orElseThrow(() -> new ShiftReportException(
                ShiftReportErrorCode.SHIFT_RUN_NOT_FOUND, "Run not found", HttpStatus.NOT_FOUND));
        ShiftReportSnapshot snapshot = repository.hasFrozenSnapshot(runId) ? readSnapshotFromDb(runId) : null;
        LlmOutcome llm = reloadLlmOutcome(run);
        return toRunResponse(run, repository.listDeliveries(runId), snapshot, llm.summary());
    }

    public ShiftReportDtos.ShiftReportRunPageResponse listRuns(String siteId, String lineId, int page, int size) {
        int pageSize = Math.min(Math.max(size, 1), 100);
        int pageNum = Math.max(page, 0);
        long total = repository.countRuns(siteId, lineId);
        int totalPages = pageSize == 0 ? 0 : (int) Math.ceil((double) total / pageSize);
        var rows = repository.listRuns(siteId, lineId, pageNum * pageSize, pageSize);
        var items = rows.stream()
                .map(r -> new ShiftReportDtos.ShiftReportRunListItem(
                        r.id(),
                        r.scheduleId(),
                        r.siteId(),
                        r.lineId(),
                        r.shiftWindowStart(),
                        r.shiftWindowEnd(),
                        r.status(),
                        r.claimEpoch(),
                        r.aiStatus(),
                        r.createdAt(),
                        r.updatedAt()))
                .toList();
        return new ShiftReportDtos.ShiftReportRunPageResponse(items, pageNum, pageSize, total, totalPages);
    }

    private LlmOutcome summarize(ScheduleRow schedule, ShiftReportSnapshot snapshot) {
        try {
            return llmService.summarize(schedule.id().toString(), llmService.toPromptJson(snapshot));
        } catch (Exception ex) {
            return new LlmOutcome("FAILED", "AI_MALFORMED", null, null);
        }
    }

    private Window resolveWindow(ScheduleRow schedule, ZoneId zone, ShiftReportTriggerRequest trigger) {
        if (trigger.shiftWindowStart() != null && trigger.shiftWindowEnd() != null) {
            return new Window(trigger.shiftWindowStart(), trigger.shiftWindowEnd());
        }
        return windowCalculator
                .latestCompletedWindow(
                        schedule, zone, clock.instant(), Duration.ofHours(properties.getMaxLookbackHours()))
                .orElseThrow(() -> new ShiftReportException(
                        ShiftReportErrorCode.SHIFT_WINDOW_INVALID,
                        "No completed shift window",
                        HttpStatus.UNPROCESSABLE_ENTITY));
    }

    private void assertScopeLive(ScheduleRow schedule) {
        if (!livenessService.isLineLive(schedule.siteId(), schedule.lineId())) {
            throw new ShiftReportException(
                    ShiftReportErrorCode.SHIFT_SCOPE_NOT_LIVE, "Site/line not active", HttpStatus.UNPROCESSABLE_ENTITY);
        }
    }

    private String resolveTimezone(String siteId) {
        return registryScopeLookup
                .findSite(siteId)
                .map(RegistryScopeLookup.SiteScopeInfo::timezone)
                .orElseThrow(() -> new ShiftReportException(
                        ShiftReportErrorCode.SHIFT_TIMEZONE_INVALID, "Site not found", HttpStatus.UNPROCESSABLE_ENTITY));
    }

    private ScheduleRow requireSchedule(UUID id) {
        return repository.findSchedule(id).orElseThrow(() -> new ShiftReportException(
                ShiftReportErrorCode.SHIFT_SCHEDULE_NOT_FOUND, "Schedule not found", HttpStatus.NOT_FOUND));
    }

    private ShiftReportException claimedConflict() {
        return new ShiftReportException(
                ShiftReportErrorCode.SHIFT_WINDOW_ALREADY_CLAIMED,
                "Shift window already claimed",
                HttpStatus.CONFLICT);
    }

    private static String renderHtml(ShiftReportSnapshot snapshot, LlmOutcome llm) {
        StringBuilder sb = new StringBuilder("<html><body><h1>Shift report</h1>");
        sb.append("<p>Site ").append(snapshot.siteId()).append(" / ").append(snapshot.lineId()).append("</p>");
        sb.append("<p>AI status: ").append(llm.aiStatus()).append("</p>");
        if (llm.summary() != null) {
            sb.append("<p>").append(llm.summary().executiveSummary()).append("</p>");
        }
        sb.append("</body></html>");
        return sb.toString();
    }

    static ShiftReportRunResponse toRunResponse(
            RunRow run,
            List<ShiftReportJdbcRepository.DeliveryRow> deliveries,
            ShiftReportSnapshot snapshot,
            ShiftReportAiSummary aiSummary) {
        return new ShiftReportRunResponse(
                run.id(),
                run.scheduleId(),
                run.siteId(),
                run.lineId(),
                run.shiftWindowStart(),
                run.shiftWindowEnd(),
                run.status(),
                run.claimEpoch(),
                run.aiStatus(),
                run.aiErrorCode(),
                run.createdAt(),
                run.updatedAt(),
                deliveries.stream()
                        .map(d -> new ShiftDeliveryResponse(
                                d.id(), d.attemptNo(), d.email(), d.outcome(), d.detail(), d.attemptedAt()))
                        .toList(),
                snapshot,
                aiSummary);
    }
}