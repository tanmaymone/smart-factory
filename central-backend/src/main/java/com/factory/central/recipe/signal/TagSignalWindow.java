package com.factory.central.recipe.signal;

import com.factory.central.ingestion.TelemetrySampleEvent;
import com.factory.central.recipe.RecipeProperties;
import com.factory.central.quality.QualityGate;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.ArrayList;
import java.util.List;

public final class TagSignalWindow {

    private final String tagCode;
    private final String unit;
    private final DerivativeMode mode;
    private final int windowSec;
    private final int maxSamples;
    private final long maxGapMs;
    private final long maxLiveSkewMs;
    private final long maxFutureSkewMs;
    private final int minSamplesRequired;
    private final int minSamplesQuadratic;
    private final int minSamplesLinear;

    private final Deque<RollingOlsEstimator.SamplePoint> samples = new ArrayDeque<>();
    private Instant lastSampleAt;
    private Instant lastIngestedAt;
    private long replayCount;
    private Instant lastReplayAt;

    private volatile TagSignalSnapshot snapshot;

    public TagSignalWindow(
            String tagCode,
            String unit,
            DerivativeMode mode,
            RecipeProperties.Signal props) {
        this.tagCode = tagCode;
        this.unit = unit;
        this.mode = mode;
        this.windowSec = props.getWindowSec();
        this.maxSamples = props.getMaxSamples();
        this.maxGapMs = props.getMaxGapMs();
        this.maxLiveSkewMs = props.getMaxLiveSkewMs();
        this.maxFutureSkewMs = props.getMaxFutureSkewMs();
        this.minSamplesQuadratic = props.getMinSamplesQuadratic();
        this.minSamplesLinear = props.getMinSamplesLinear();
        this.minSamplesRequired =
                mode == DerivativeMode.QUADRATIC ? minSamplesQuadratic : minSamplesLinear;
        this.snapshot = emptySnapshot(SignalStatus.WARMING_UP, false, null);
    }

    public String tagCode() {
        return tagCode;
    }

    public TagSignalSnapshot snapshot() {
        return snapshot;
    }

    public static final IngestGuardrails HISTORICAL_ONLINE =
            new IngestGuardrails(true, null, false, null);

    public record IngestOutcome(boolean statusOrValidityChanged, boolean liveReplayIgnored, String resetReason) {}

    public synchronized IngestOutcome ingestHistorical(Instant eventTime, Double numericValue, String quality) {
        Object value = numericValue;
        TelemetrySampleEvent event = new TelemetrySampleEvent(
                "", "", tagCode, value, quality, eventTime, eventTime);
        return ingest(event, HISTORICAL_ONLINE);
    }

    public synchronized IngestOutcome ingest(TelemetrySampleEvent event, IngestGuardrails guardrails) {
        long skewMs = Duration.between(event.sourceTimestamp(), event.ingestedAt()).toMillis();
        if (skewMs > maxLiveSkewMs) {
            replayCount++;
            lastReplayAt = event.sourceTimestamp();
            if (samples.isEmpty()) {
                snapshot = emptySnapshot(SignalStatus.REPLAY, false, "REPLAY_BACKLOG");
                return new IngestOutcome(true, true, "REPLAY_BACKLOG");
            }
            return new IngestOutcome(false, true, null);
        }
        if (skewMs < -maxFutureSkewMs) {
            return new IngestOutcome(false, true, null);
        }

        if (!guardrails.edgeOnline()) {
            String reason = guardrails.edgeResetReason();
            clearSamples(SignalStatus.STALE, false, reason);
            return new IngestOutcome(true, false, reason);
        }
        if (guardrails.tagStale()) {
            String reason = guardrails.tagStaleReason();
            clearSamples(SignalStatus.STALE, false, reason);
            return new IngestOutcome(true, false, reason);
        }

        if (!QualityGate.requireGood(event.quality())) {
            String q = event.quality() == null || event.quality().isBlank()
                    ? "UNKNOWN"
                    : event.quality().trim().toUpperCase();
            String reason = "QUALITY_" + q;
            clearSamples(SignalStatus.RESET, false, reason);
            return new IngestOutcome(true, false, reason);
        }
        Double numeric = coerceNumeric(event.value());
        if (numeric == null) {
            clearSamples(SignalStatus.RESET, false, "NON_FINITE_VALUE");
            return new IngestOutcome(true, false, "NON_FINITE_VALUE");
        }

        SignalStatus priorStatus = snapshot.status();
        boolean priorValid = snapshot.valid();

        boolean replacedTail = false;
        boolean gapReset = false;
        Instant sourceTimestamp = event.sourceTimestamp();

        if (lastSampleAt != null) {
            if (sourceTimestamp.isBefore(lastSampleAt)) {
                return new IngestOutcome(false, false, null);
            } else if (sourceTimestamp.equals(lastSampleAt)) {
                if (!samples.isEmpty()) {
                    RollingOlsEstimator.SamplePoint tail = samples.removeLast();
                    samples.addLast(new RollingOlsEstimator.SamplePoint(tail.timestamp(), numeric));
                    lastIngestedAt = event.ingestedAt();
                    replacedTail = true;
                } else if (lastIngestedAt != null
                        && Duration.between(lastIngestedAt, event.ingestedAt()).toMillis() > maxGapMs) {
                    return new IngestOutcome(false, false, null);
                }
            } else if (!samples.isEmpty()
                    && Duration.between(lastSampleAt, sourceTimestamp).toMillis() > maxGapMs) {
                samples.clear();
                gapReset = true;
            }
        }

        if (!replacedTail) {
            samples.addLast(new RollingOlsEstimator.SamplePoint(sourceTimestamp, numeric));
            lastSampleAt = sourceTimestamp;
            lastIngestedAt = event.ingestedAt();
        }

        evictOld(sourceTimestamp);

        if (gapReset) {
            rebuildSnapshot(SignalStatus.RESET, false, "MAX_GAP_EXCEEDED", 1);
        } else if (samples.size() < minSamplesRequired) {
            rebuildSnapshot(SignalStatus.WARMING_UP, false, null, samples.size());
        } else {
            RollingOlsEstimator.EstimateResult est =
                    RollingOlsEstimator.estimate(new ArrayList<>(samples), mode, minSamplesQuadratic, minSamplesLinear);
            if (!est.valid()) {
                rebuildSnapshot(SignalStatus.RESET, false, est.failureReason(), samples.size());
            } else {
                snapshot = new TagSignalSnapshot(
                        tagCode,
                        unit,
                        mode,
                        SignalStatus.VALID,
                        est.filteredValue(),
                        est.d1Value(),
                        est.d2Value(),
                        est.r2(),
                        samples.size(),
                        minSamplesRequired,
                        windowSec,
                        true,
                        lastSampleAt,
                        lastIngestedAt,
                        null,
                        lastReplayAt,
                        replayCount);
            }
        }

        boolean changed = priorStatus != snapshot.status() || priorValid != snapshot.valid();
        String resetReason = gapReset ? "MAX_GAP_EXCEEDED" : snapshot.resetReason();
        if (!changed && resetReason == null && snapshot.status() == SignalStatus.RESET) {
            resetReason = snapshot.resetReason();
        }
        return new IngestOutcome(changed, false, resetReason);
    }

    public synchronized boolean applyReadTimeGapExpiry(Instant now) {
        return applyReadTimeGapExpiry(now, maxGapMs);
    }

    public synchronized boolean applyReadTimeGapExpiry(Instant now, long gapMs) {
        if (samples.isEmpty() || lastIngestedAt == null) {
            return false;
        }
        if (Duration.between(lastIngestedAt, now).toMillis() > gapMs) {
            samples.clear();
            rebuildSnapshot(SignalStatus.RESET, false, "MAX_GAP_EXCEEDED", 0);
            return true;
        }
        return false;
    }

    public synchronized boolean applyEdgeOrStale(String resetReason, boolean stale) {
        clearSamples(stale ? SignalStatus.STALE : SignalStatus.RESET, false, resetReason);
        return true;
    }

    public synchronized boolean resetInPlace(String resetReason) {
        samples.clear();
        rebuildSnapshot(SignalStatus.RESET, false, resetReason, 0);
        return true;
    }

    private void clearSamples(SignalStatus status, boolean valid, String reason) {
        samples.clear();
        rebuildSnapshot(status, valid, reason, 0);
    }

    private void evictOld(Instant latest) {
        Instant cutoff = latest.minusSeconds(windowSec);
        while (!samples.isEmpty() && samples.peekFirst().timestamp().isBefore(cutoff)) {
            samples.pollFirst();
        }
        while (samples.size() > maxSamples) {
            samples.pollFirst();
        }
    }

    private void rebuildSnapshot(SignalStatus status, boolean valid, String resetReason, int sampleCount) {
        Double filtered = status == SignalStatus.VALID ? snapshot.filteredValue() : null;
        Double d1 = status == SignalStatus.VALID ? snapshot.d1Value() : null;
        Double d2 = status == SignalStatus.VALID ? snapshot.d2Value() : null;
        Double r2 = status == SignalStatus.VALID ? snapshot.r2() : null;
        if (status != SignalStatus.VALID) {
            filtered = null;
            d1 = null;
            d2 = null;
            r2 = null;
        }
        if (status == SignalStatus.WARMING_UP) {
            filtered = null;
            d1 = null;
            d2 = null;
            r2 = null;
        }
        if (status == SignalStatus.VALID && sampleCount >= minSamplesRequired) {
            RollingOlsEstimator.EstimateResult est =
                    RollingOlsEstimator.estimate(new ArrayList<>(samples), mode, minSamplesQuadratic, minSamplesLinear);
            if (est.valid()) {
                filtered = est.filteredValue();
                d1 = est.d1Value();
                d2 = est.d2Value();
                r2 = est.r2();
            }
        }
        snapshot = new TagSignalSnapshot(
                tagCode,
                unit,
                mode,
                status,
                filtered,
                d1,
                d2,
                r2,
                sampleCount,
                minSamplesRequired,
                windowSec,
                valid,
                lastSampleAt,
                lastIngestedAt,
                resetReason,
                lastReplayAt,
                replayCount);
    }

    private TagSignalSnapshot emptySnapshot(SignalStatus status, boolean valid, String resetReason) {
        return new TagSignalSnapshot(
                tagCode,
                unit,
                mode,
                status,
                null,
                null,
                null,
                null,
                0,
                minSamplesRequired,
                windowSec,
                valid,
                lastSampleAt,
                lastIngestedAt,
                resetReason,
                lastReplayAt,
                replayCount);
    }

    private static Double coerceNumeric(Object value) {
        if (!(value instanceof Number n)) {
            return null;
        }
        double d = n.doubleValue();
        return Double.isFinite(d) ? d : null;
    }

    public record IngestGuardrails(boolean edgeOnline, String edgeResetReason, boolean tagStale, String tagStaleReason) {}
}