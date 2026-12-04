package com.factory.central.batchai.service;

import com.factory.central.batchai.web.dto.BatchPhaseSummaryDtos.TagPhaseTelemetryStatsDto;
import com.factory.central.ingestion.read.TelemetryWindowReadPort.TelemetrySampleRow;
import com.factory.central.recipe.PhaseSignalAggregateView;
import com.factory.central.recipe.TargetSetpointView;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;

final class BatchPhaseTelemetryStatsBuilder {

    private BatchPhaseTelemetryStatsBuilder() {}

    static Map<String, TagAccumulator> newAccumulators(Iterable<String> tagCodes) {
        Map<String, TagAccumulator> map = new HashMap<>();
        for (String code : tagCodes) {
            map.put(code, new TagAccumulator(code));
        }
        return map;
    }

    static void ingestSample(Map<String, TagAccumulator> acc, TelemetrySampleRow row) {
        TagAccumulator tag = acc.get(row.tagCode());
        if (tag != null) {
            tag.addSample(row.time(), row.numericValue());
        }
    }

    static Map<String, TagPhaseTelemetryStatsDto> finalizeStats(
            Map<String, TagAccumulator> acc,
            Map<String, PhaseSignalAggregateView> signals,
            Map<String, TargetSetpointView> setpoints,
            Map<String, String> units,
            double durationSec) {
        Map<String, TagPhaseTelemetryStatsDto> out = new HashMap<>();
        for (TagAccumulator tag : acc.values()) {
            TargetSetpointView sp = setpoints.get(tag.tagCode);
            PhaseSignalAggregateView sig = signals.get(tag.tagCode);
            out.put(tag.tagCode, tag.toDto(sp, sig, units.get(tag.tagCode), durationSec));
        }
        return Map.copyOf(out);
    }

    static final class TagAccumulator {
        private final String tagCode;
        private long sampleCount;
        private Double min;
        private Double max;
        private double sum;
        private Double firstValue;
        private Double lastValue;
        private Instant lastTime;
        private double timeAtTargetSec;

        TagAccumulator(String tagCode) {
            this.tagCode = tagCode;
        }

        String tagCode() {
            return tagCode;
        }

        void addSample(Instant time, double value) {
            if (!Double.isFinite(value)) {
                return;
            }
            if (sampleCount == 0) {
                firstValue = value;
            }
            sampleCount++;
            sum += value;
            min = min == null ? value : Math.min(min, value);
            max = max == null ? value : Math.max(max, value);
            lastValue = value;
            lastTime = time;
        }

        void closeInterval(Instant intervalEnd, TargetSetpointView setpoint, double deadband) {
            if (lastTime == null || sampleCount == 0) {
                return;
            }
            if (setpoint == null || !Double.isFinite(setpoint.targetValue())) {
                return;
            }
            double tau = tolerance(setpoint, deadband);
            if (lastValue != null && Math.abs(lastValue - setpoint.targetValue()) <= tau) {
                long ms = Math.max(0, Duration.between(lastTime, intervalEnd).toMillis());
                timeAtTargetSec += ms / 1000.0;
            }
        }

        void holdSegment(Instant from, Instant to, double value, TargetSetpointView setpoint, double deadband) {
            if (setpoint == null || !Double.isFinite(setpoint.targetValue())) {
                return;
            }
            double tau = tolerance(setpoint, deadband);
            if (Math.abs(value - setpoint.targetValue()) <= tau) {
                long ms = Math.max(0, Duration.between(from, to).toMillis());
                timeAtTargetSec += ms / 1000.0;
            }
        }

        TagPhaseTelemetryStatsDto toDto(
                TargetSetpointView setpoint,
                PhaseSignalAggregateView sig,
                String unit,
                double durationSec) {
            Double mean = sampleCount == 0 ? null : sum / sampleCount;
            Double target = setpoint == null ? null : setpoint.targetValue();
            Double tolerance = setpoint == null ? null : setpoint.tolerance();
            Double ratio = durationSec > 0 ? Math.min(1.0, timeAtTargetSec / durationSec) : 0.0;
            Double overshoot = computeOvershoot(setpoint);
            return new TagPhaseTelemetryStatsDto(
                    tagCode,
                    unit,
                    sampleCount,
                    min,
                    max,
                    mean,
                    firstValue,
                    lastValue,
                    target,
                    tolerance,
                    sampleCount == 0 ? null : timeAtTargetSec,
                    sampleCount == 0 ? null : ratio,
                    overshoot,
                    sig == null ? null : sig.peakAbsD1(),
                    sig == null ? null : sig.peakAbsD2(),
                    sig == null ? null : sig.meanD1(),
                    sig == null ? null : sig.meanD2(),
                    sig == null ? 0 : sig.validDerivativeCount(),
                    sig == null ? null : sig.meanR2());
        }

        private Double computeOvershoot(TargetSetpointView setpoint) {
            if (setpoint == null || sampleCount < 1 || firstValue == null || min == null || max == null) {
                return null;
            }
            double t = setpoint.targetValue();
            double tau = tolerance(setpoint, 0.0);
            if (firstValue < t) {
                return Math.max(0.0, max - t);
            }
            if (firstValue > t) {
                return Math.max(0.0, t - min);
            }
            return Math.max(0.0, Math.max(Math.abs(max - t), Math.abs(min - t)) - tau);
        }

        private static double tolerance(TargetSetpointView setpoint, double deadband) {
            if (setpoint.tolerance() != null && setpoint.tolerance() >= 0) {
                return setpoint.tolerance();
            }
            if (deadband > 0) {
                return deadband;
            }
            double t = setpoint.targetValue();
            return Math.max(0.01 * Math.abs(t), 1e-6);
        }
    }
}