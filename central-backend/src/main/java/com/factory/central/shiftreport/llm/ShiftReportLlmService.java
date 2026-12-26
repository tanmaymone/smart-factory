package com.factory.central.shiftreport.llm;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.factory.central.shiftreport.ShiftReportDtos.ShiftReportAiSummary;
import com.factory.central.shiftreport.ShiftReportDtos.ShiftReportSnapshot;
import com.factory.central.shiftreport.ShiftReportProperties;
import java.net.URI;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

@Service
public class ShiftReportLlmService {

    public record LlmOutcome(String aiStatus, String aiErrorCode, ShiftReportAiSummary summary, JsonNode raw) {}

    private final ObjectMapper objectMapper;
    private final ShiftReportProperties properties;
    private final ShiftReportLlmParser parser;
    private final RestClient restClient;
    private final Map<String, Integer> failures = new ConcurrentHashMap<>();
    private final Map<String, Long> circuitOpenUntil = new ConcurrentHashMap<>();

    public ShiftReportLlmService(ObjectMapper objectMapper, ShiftReportProperties properties, ShiftReportLlmParser parser) {
        this.objectMapper = objectMapper;
        this.properties = properties;
        this.parser = parser;
        ShiftReportProperties.Llm llm = properties.getLlm();
        HttpClient httpClient =
                HttpClient.newBuilder().connectTimeout(Duration.ofMillis(llm.getConnectTimeoutMs())).build();
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(httpClient);
        factory.setReadTimeout(Duration.ofMillis(llm.getTimeoutMs()));
        this.restClient = RestClient.builder().requestFactory(factory).build();
    }

    public LlmOutcome summarize(String scheduleId, String promptJson) {
        if (!llmEnabled()) {
            return new LlmOutcome("SKIPPED", null, null, null);
        }
        if (circuitOpen(scheduleId)) {
            return new LlmOutcome("UNAVAILABLE", "AI_CIRCUIT_OPEN", null, null);
        }
        try {
            String content = callLlm(promptJson);
            ShiftReportAiSummary summary = parser.parse(content);
            recordSuccess(scheduleId);
            JsonNode raw = objectMapper.readTree(content);
            return new LlmOutcome("OK", null, summary, raw);
        } catch (LlmFailure ex) {
            recordFailure(scheduleId);
            return new LlmOutcome(ex.status, ex.code, null, null);
        } catch (Exception ex) {
            recordFailure(scheduleId);
            return new LlmOutcome("FAILED", "AI_MALFORMED", null, null);
        }
    }

    public boolean llmEnabled() {
        ShiftReportProperties.Llm llm = properties.getLlm();
        if (!llm.isEnabled() || llm.getModelId() == null || llm.getModelId().isBlank()) {
            return false;
        }
        if ("DEEPINFRA".equalsIgnoreCase(llm.getProvider())
                && (llm.getApiKey() == null || llm.getApiKey().isBlank())) {
            return false;
        }
        return true;
    }

    private String callLlm(String userPrompt) {
        ShiftReportProperties.Llm llm = properties.getLlm();
        validateDeepInfra(llm);
        String system =
                "You are an industrial shift report adviser. Respond with JSON only. Never include PII. Advisory only.";
        var body = Map.of(
                "model",
                llm.getModelId(),
                "temperature",
                llm.getTemperature(),
                "max_tokens",
                llm.getMaxTokens(),
                "messages",
                List.of(
                        Map.of("role", "system", "content", system),
                        Map.of("role", "user", "content", userPrompt)));
        try {
            String raw = restClient
                    .post()
                    .uri(completionsUri(llm))
                    .contentType(MediaType.APPLICATION_JSON)
                    .header("Authorization", authHeader(llm))
                    .body(body)
                    .retrieve()
                    .body(String.class);
            return extractContent(raw);
        } catch (ResourceAccessException ex) {
            if (ex.getMessage() != null && ex.getMessage().toLowerCase().contains("timeout")) {
                throw new LlmFailure("UNAVAILABLE", "AI_TIMEOUT");
            }
            throw new LlmFailure("UNAVAILABLE", "AI_UNAVAILABLE");
        } catch (RestClientResponseException ex) {
            throw new LlmFailure("UNAVAILABLE", "AI_UNAVAILABLE");
        } catch (Exception ex) {
            throw new LlmFailure("FAILED", "AI_MALFORMED");
        }
    }

    private static String extractContent(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new LlmFailure("UNAVAILABLE", "AI_UNAVAILABLE");
        }
        JsonNode root;
        try {
            root = new ObjectMapper().readTree(raw);
        } catch (Exception ex) {
            throw new LlmFailure("FAILED", "AI_MALFORMED");
        }
        var content = root.path("choices").path(0).path("message").path("content").asText(null);
        if (content == null || content.isBlank()) {
            throw new LlmFailure("FAILED", "AI_MALFORMED");
        }
        return content;
    }

    private static void validateDeepInfra(ShiftReportProperties.Llm llm) {
        if (!"DEEPINFRA".equalsIgnoreCase(llm.getProvider())) {
            return;
        }
        URI uri = URI.create(llm.getBaseUrl());
        if (!"https".equalsIgnoreCase(uri.getScheme()) || !"api.deepinfra.com".equalsIgnoreCase(uri.getHost())) {
            throw new LlmFailure("UNAVAILABLE", "AI_UNAVAILABLE");
        }
    }

    private static URI completionsUri(ShiftReportProperties.Llm llm) {
        String base = llm.getBaseUrl().endsWith("/") ? llm.getBaseUrl().substring(0, llm.getBaseUrl().length() - 1) : llm.getBaseUrl();
        return URI.create(base + "/chat/completions");
    }

    private static String authHeader(ShiftReportProperties.Llm llm) {
        if (llm.getApiKey() == null || llm.getApiKey().isBlank()) {
            return "Bearer ";
        }
        return "Bearer " + llm.getApiKey();
    }

    private boolean circuitOpen(String scheduleId) {
        Long until = circuitOpenUntil.get(scheduleId);
        return until != null && until > System.currentTimeMillis();
    }

    private void recordFailure(String scheduleId) {
        int n = failures.merge(scheduleId, 1, Integer::sum);
        if (n >= properties.getCircuitBreaker().getFailureThreshold()) {
            circuitOpenUntil.put(
                    scheduleId, System.currentTimeMillis() + properties.getCircuitBreaker().getOpenDurationMs());
            failures.put(scheduleId, 0);
        }
    }

    private void recordSuccess(String scheduleId) {
        failures.put(scheduleId, 0);
        circuitOpenUntil.remove(scheduleId);
    }

    public String toPromptJson(ShiftReportSnapshot snapshot) throws Exception {
        return objectMapper.writeValueAsString(snapshot);
    }

    private static final class LlmFailure extends RuntimeException {
        final String status;
        final String code;

        LlmFailure(String status, String code) {
            super(code);
            this.status = status;
            this.code = code;
        }
    }
}