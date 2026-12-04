package com.factory.central.batchai.llm;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.factory.central.batchai.BatchAiProperties;
import java.net.URI;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

@Component
@ConditionalOnProperty(name = "app.batchai.enabled", havingValue = "true")
public class OpenAiCompatibleBatchSuggestionClient implements BatchSuggestionModelClient {

    private final RestClient restClient;
    private final ObjectMapper objectMapper;
    private final BatchAiProperties properties;

    public OpenAiCompatibleBatchSuggestionClient(ObjectMapper objectMapper, BatchAiProperties properties) {
        this.objectMapper = objectMapper;
        this.properties = properties;
        validateConfig();
        Duration connect = Duration.ofMillis(properties.getLlm().getConnectTimeoutMs());
        Duration read = Duration.ofMillis(properties.getLlm().getTimeoutMs());
        HttpClient httpClient = HttpClient.newBuilder().connectTimeout(connect).build();
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(httpClient);
        factory.setReadTimeout(read);
        this.restClient = RestClient.builder().requestFactory(factory).build();
    }

    @Override
    public ModelSuggestionOutput generate(ModelSuggestionRequest request) {
        URI uri = completionsUri();
        ObjectNode body = objectMapper.createObjectNode();
        body.put("model", request.modelId());
        body.put("temperature", properties.getLlm().getTemperature());
        body.put("max_tokens", properties.getLlm().getMaxTokens());
        body.set(
                "messages",
                objectMapper.valueToTree(List.of(
                        Map.of("role", "system", "content", request.systemPrompt()),
                        Map.of("role", "user", "content", request.userPrompt()))));
        body.set("response_format", responseFormat());
        String rawResponse;
        try {
            rawResponse = restClient
                    .post()
                    .uri(uri)
                    .contentType(MediaType.APPLICATION_JSON)
                    .header("Authorization", authorizationHeader())
                    .body(body.toString())
                    .retrieve()
                    .body(String.class);
        } catch (ResourceAccessException ex) {
            if (isTimeout(ex)) {
                throw new ModelClientException(ModelClientException.Reason.TIMEOUT, ex.getMessage());
            }
            throw new ModelClientException(ModelClientException.Reason.UNAVAILABLE, ex.getMessage());
        } catch (RestClientResponseException ex) {
            throw new ModelClientException(
                    ModelClientException.Reason.UNAVAILABLE,
                    "LLM HTTP " + ex.getStatusCode().value() + ": " + ex.getStatusText());
        }
        if (rawResponse == null || rawResponse.isBlank()) {
            throw new ModelClientException(ModelClientException.Reason.UNAVAILABLE, "Empty LLM response body");
        }
        String content = extractAssistantContent(rawResponse);
        return new ModelSuggestionOutput(null, null, List.of(), List.of(), content);
    }

    private String extractAssistantContent(String rawResponse) {
        try {
            JsonNode root = objectMapper.readTree(rawResponse);
            JsonNode choices = root.path("choices");
            if (!choices.isArray() || choices.isEmpty()) {
                throw new ModelClientException(ModelClientException.Reason.MALFORMED_OUTPUT, "choices array missing");
            }
            JsonNode content = choices.get(0).path("message").path("content");
            if (!content.isTextual() || content.asText().isBlank()) {
                throw new ModelClientException(ModelClientException.Reason.MALFORMED_OUTPUT, "message content missing");
            }
            return content.asText();
        } catch (ModelClientException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new ModelClientException(ModelClientException.Reason.MALFORMED_OUTPUT, "Failed to parse LLM envelope");
        }
    }

    private ObjectNode responseFormat() {
        ObjectNode format = objectMapper.createObjectNode();
        format.put("type", "json_schema");
        ObjectNode schema = format.putObject("json_schema");
        schema.put("name", "batch_suggestion");
        schema.put("strict", true);
        schema.set("schema", jsonSchema());
        return format;
    }

    private ObjectNode jsonSchema() {
        ObjectNode schema = objectMapper.createObjectNode();
        schema.put("type", "object");
        ObjectNode props = schema.putObject("properties");
        props.putObject("summaryText").put("type", "string");
        props.putObject("confidenceScore").put("type", "number");
        ObjectNode evidence = props.putObject("evidenceCited");
        evidence.put("type", "array");
        evidence.putObject("items").put("type", "string");
        ObjectNode actions = props.putObject("proposedActions");
        actions.put("type", "array");
        ObjectNode item = actions.putObject("items");
        item.put("type", "object");
        ObjectNode actionProps = item.putObject("properties");
        actionProps.putObject("tagCode").put("type", "string");
        actionProps.putObject("proposedValue");
        actionProps.putObject("rationale").put("type", "string");
        actionProps.putObject("expectedEffect").put("type", "string");
        item.set(
                "required",
                objectMapper.valueToTree(List.of("tagCode", "proposedValue", "rationale", "expectedEffect")));
        schema.set("required", objectMapper.valueToTree(List.of("summaryText", "evidenceCited", "proposedActions")));
        schema.putArray("additionalProperties").removeAll();
        return schema;
    }

    private URI completionsUri() {
        String base = properties.getLlm().getBaseUrl().trim();
        if (base.endsWith("/")) {
            base = base.substring(0, base.length() - 1);
        }
        return URI.create(base + "/chat/completions");
    }

    private String authorizationHeader() {
        String key = properties.getLlm().getApiKey();
        if (key == null || key.isBlank()) {
            return "Bearer ";
        }
        return "Bearer " + key.trim();
    }

    private void validateConfig() {
        String provider = properties.getLlm().getProvider();
        if ("DEEPINFRA".equalsIgnoreCase(provider)) {
            URI uri = URI.create(properties.getLlm().getBaseUrl());
            if (!"https".equalsIgnoreCase(uri.getScheme())) {
                throw new ModelClientException(ModelClientException.Reason.CONFIG_INVALID, "DeepInfra requires HTTPS");
            }
            if (!"api.deepinfra.com".equalsIgnoreCase(uri.getHost())) {
                throw new ModelClientException(ModelClientException.Reason.CONFIG_INVALID, "DeepInfra host must be api.deepinfra.com");
            }
            if (uri.getUserInfo() != null) {
                throw new ModelClientException(ModelClientException.Reason.CONFIG_INVALID, "LLM URI must not contain userinfo");
            }
            int port = uri.getPort();
            if (port != -1 && port != 443) {
                throw new ModelClientException(ModelClientException.Reason.CONFIG_INVALID, "DeepInfra port must be 443");
            }
            if (properties.getLlm().getApiKey() == null || properties.getLlm().getApiKey().isBlank()) {
                throw new ModelClientException(ModelClientException.Reason.CONFIG_INVALID, "DeepInfra api-key is required");
            }
            if (properties.getLlm().getTimeoutMs() > 120_000) {
                throw new ModelClientException(ModelClientException.Reason.CONFIG_INVALID, "LLM timeout exceeds 120s cap");
            }
        }
        int timeout = properties.getLlm().getTimeoutMs();
        if (timeout < 1000 || timeout > 120_000) {
            throw new ModelClientException(ModelClientException.Reason.CONFIG_INVALID, "LLM timeout out of range");
        }
    }

    private static boolean isTimeout(ResourceAccessException ex) {
        String message = ex.getMessage() == null ? "" : ex.getMessage().toLowerCase(Locale.ROOT);
        return message.contains("timeout") || message.contains("timed out");
    }
}