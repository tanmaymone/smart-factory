package com.factory.central.batchai;

import com.factory.central.batchai.domain.BatchAiErrorCode;
import com.factory.central.batchai.domain.SuggestionDismissalReason;
import com.factory.central.batchai.domain.SuggestionGuardrailStatus;
import com.factory.central.batchai.llm.ModelClientException;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import org.springframework.stereotype.Component;

@Component
public class BatchAiMetrics {

    private final MeterRegistry meterRegistry;
    private final BatchAiProperties properties;

    public BatchAiMetrics(MeterRegistry meterRegistry, BatchAiProperties properties) {
        this.meterRegistry = meterRegistry;
        this.properties = properties;
    }

    public Timer.Sample startInferenceSample() {
        return Timer.start(meterRegistry);
    }

    public void recordInference(Timer.Sample sample, String status) {
        sample.stop(inferenceTimer(status));
    }

    private Timer inferenceTimer(String status) {
        return Timer.builder("batchai.inference.duration")
                .tag("provider", providerTag())
                .tag("status", status == null ? "ERROR" : status)
                .publishPercentileHistogram(true)
                .serviceLevelObjectives(
                        java.time.Duration.ofMillis(500),
                        java.time.Duration.ofSeconds(1),
                        java.time.Duration.ofSeconds(2),
                        java.time.Duration.ofSeconds(5),
                        java.time.Duration.ofSeconds(10),
                        java.time.Duration.ofSeconds(12),
                        java.time.Duration.ofSeconds(15),
                        java.time.Duration.ofSeconds(20))
                .register(meterRegistry);
    }

    public void recordSuggestion(String siteId, String lineId, String outcome) {
        meterRegistry
                .counter(
                        "batchai.suggestions",
                        "site_id",
                        normalize(siteId),
                        "line_id",
                        normalize(lineId),
                        "provider",
                        providerTag(),
                        "outcome",
                        outcome)
                .increment();
    }

    public void recordDisposition(String siteId, String lineId, String disposition, String reason) {
        meterRegistry
                .counter(
                        "batchai.suggestion.disposition",
                        "site_id",
                        normalize(siteId),
                        "line_id",
                        normalize(lineId),
                        "disposition",
                        disposition,
                        "reason",
                        reason == null ? "NONE" : reason)
                .increment();
    }

    public static String outcomeFromGuardrail(SuggestionGuardrailStatus status, boolean diagnosticOnly) {
        if (diagnosticOnly) {
            return "CREATED_DIAGNOSTIC";
        }
        return switch (status) {
            case PASSED -> "CREATED_PASSED";
            case PARTIAL_BLOCKED -> "CREATED_PARTIAL";
            case BLOCKED_BY_GUARDRAIL -> "CREATED_BLOCKED";
            case DIAGNOSTIC_ONLY -> "CREATED_DIAGNOSTIC";
        };
    }

    public static String outcomeFromError(String code) {
        if (BatchAiErrorCode.CONTEXT_INCOMPLETE.equals(code)) {
            return "CONTEXT_INCOMPLETE";
        }
        if (BatchAiErrorCode.AI_RATE_LIMITED.equals(code)) {
            return "RATE_LIMITED";
        }
        if (BatchAiErrorCode.AI_CIRCUIT_OPEN.equals(code)) {
            return "CIRCUIT_OPEN";
        }
        if (BatchAiErrorCode.AI_PROVIDER_TIMEOUT.equals(code)) {
            return "TIMEOUT";
        }
        if (BatchAiErrorCode.AI_PROVIDER_UNAVAILABLE.equals(code)) {
            return "PROVIDER_UNAVAILABLE";
        }
        if (BatchAiErrorCode.AI_PROVIDER_INVALID_RESPONSE.equals(code)) {
            return "MALFORMED_OUTPUT";
        }
        if (BatchAiErrorCode.AI_SUGGESTIONS_DISABLED.equals(code)) {
            return "DISABLED";
        }
        return "ERROR";
    }

    public static String inferenceStatusFromModelReason(ModelClientException.Reason reason) {
        return switch (reason) {
            case TIMEOUT -> "TIMEOUT";
            case UNAVAILABLE -> "UNAVAILABLE";
            case MALFORMED_OUTPUT -> "MALFORMED_OUTPUT";
            case CONFIG_INVALID -> "ERROR";
        };
    }

    public static String dismissalReasonTag(SuggestionDismissalReason reason) {
        return reason == null ? "NONE" : reason.name();
    }

    private String providerTag() {
        String provider = properties.getLlm().getProvider();
        if (provider == null) {
            return "OTHER";
        }
        String normalized = provider.trim().toUpperCase();
        if ("LOCAL_OPENAI".equals(normalized) || "DEEPINFRA".equals(normalized)) {
            return normalized;
        }
        return "OTHER";
    }

    private static String normalize(String value) {
        return value == null || value.isBlank() ? "unknown" : value.trim();
    }
}