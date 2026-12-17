package com.factory.central.logbook.service.evidence;

import com.factory.central.logbook.LogbookProperties;
import com.factory.central.logbook.service.LogbookEvidenceService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.UUID;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

@Component
@ConditionalOnProperty(name = "app.logbook.evidence-review.enabled", havingValue = "true")
public class DeepInfraLogbookEvidenceVisionClient implements LogbookEvidenceVisionClient {

    private final RestClient restClient;
    private final ObjectMapper objectMapper;
    private final LogbookProperties properties;
    private final LogbookEvidenceService evidenceService;

    public DeepInfraLogbookEvidenceVisionClient(
            ObjectMapper objectMapper, LogbookProperties properties, LogbookEvidenceService evidenceService) {
        this.objectMapper = objectMapper;
        this.properties = properties;
        this.evidenceService = evidenceService;
        URI base = validateBaseUrl(properties.getEvidenceReview().getBaseUrl());
        int timeoutSec = properties.getEvidenceReview().getTimeoutSeconds();
        HttpClient httpClient =
                HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).followRedirects(HttpClient.Redirect.NEVER).build();
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(httpClient);
        factory.setReadTimeout(Duration.ofSeconds(timeoutSec));
        this.restClient = RestClient.builder().baseUrl(base.toString()).requestFactory(factory).build();
    }

    @Override
    public List<VisionReadingVerdict> reviewPhoto(String objectKey, List<VisionReadingContext> readings) {
        byte[] jpeg;
        var stored = evidenceService.openObjectByKey(objectKey);
        try (var in = stored.stream()) {
            jpeg = in.readAllBytes();
        } catch (IOException ex) {
            throw new IllegalStateException("Failed to read evidence object", ex);
        }
        String b64 = Base64.getEncoder().encodeToString(jpeg);
        ObjectNode body = objectMapper.createObjectNode();
        body.put("model", properties.getEvidenceReview().getModelId());
        body.put("temperature", 0);
        body.put("max_tokens", 800);
        ArrayNode messages = body.putArray("messages");
        ObjectNode user = messages.addObject();
        user.put("role", "user");
        ArrayNode content = user.putArray("content");
        content.addObject().put("type", "text").put("text", buildPrompt(readings));
        ObjectNode imagePart = content.addObject();
        imagePart.put("type", "image_url");
        imagePart.putObject("image_url").put("url", "data:image/jpeg;base64," + b64);
        body.set("response_format", responseFormat());
        String raw = restClient
                .post()
                .uri("/chat/completions")
                .contentType(MediaType.APPLICATION_JSON)
                .header("Authorization", "Bearer " + properties.getEvidenceReview().getApiKey())
                .body(body.toString())
                .retrieve()
                .body(String.class);
        return parseVerdicts(raw, readings);
    }

    private List<VisionReadingVerdict> parseVerdicts(String raw, List<VisionReadingContext> readings) {
        try {
            JsonNode root = objectMapper.readTree(raw);
            JsonNode choices = root.path("choices");
            if (!choices.isArray() || choices.isEmpty()) {
                throw new IllegalStateException("empty choices");
            }
            String content = choices.get(0).path("message").path("content").asText("");
            JsonNode json = objectMapper.readTree(content);
            JsonNode reviews = json.path("reviews");
            List<VisionReadingVerdict> out = new ArrayList<>();
            if (reviews.isArray()) {
                for (JsonNode node : reviews) {
                    UUID id = UUID.fromString(node.path("readingId").asText());
                    String verdict = node.path("verdict").asText();
                    String issues = node.path("issues").isNull() ? null : node.path("issues").asText();
                    out.add(new VisionReadingVerdict(id, verdict, issues));
                }
            }
            return out;
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to parse vision response", ex);
        }
    }

    private static ObjectNode responseFormat(ObjectMapper mapper) {
        ObjectNode format = mapper.createObjectNode();
        format.put("type", "json_schema");
        ObjectNode schema = format.putObject("json_schema");
        schema.put("name", "evidence_reviews");
        schema.put("strict", true);
        ObjectNode schemaBody = schema.putObject("schema");
        schemaBody.put("type", "object");
        ObjectNode reviews = schemaBody.putObject("properties").putObject("reviews");
        reviews.put("type", "array");
        ObjectNode item = reviews.putObject("items");
        item.put("type", "object");
        ObjectNode props = item.putObject("properties");
        props.putObject("readingId").put("type", "string");
        ObjectNode verdict = props.putObject("verdict");
        verdict.put("type", "string");
        verdict.putArray("enum").add("OK").add("NOT_OK");
        props.putObject("issues").put("type", "string");
        item.putArray("required").add("readingId").add("verdict");
        schemaBody.putArray("required").add("reviews");
        return format;
    }

    private ObjectNode responseFormat() {
        return responseFormat(objectMapper);
    }

    private static String buildPrompt(List<VisionReadingContext> readings) {
        StringBuilder sb = new StringBuilder(
                "You review operator photos of physical gauges/panels for a manufacturing logbook. "
                        + "Compare each typed reading to what is visible in the photo. "
                        + "Return JSON only. verdict OK if consistent or unreadable dial with plausible context; "
                        + "NOT_OK with short issues if photo is not an indicator, unreadable, or dial disagrees with typed value. "
                        + "Do not suggest corrected numbers.\nReadings:\n");
        for (VisionReadingContext ctx : readings) {
            sb.append("- ")
                    .append(ctx.readingId())
                    .append(" | ")
                    .append(ctx.parameterName())
                    .append(" | unit=")
                    .append(ctx.unit() == null ? "" : ctx.unit())
                    .append(" | typed=")
                    .append(ctx.valueText())
                    .append("\n");
        }
        return sb.toString();
    }

    static URI validateBaseUrl(String baseUrl) {
        URI uri = URI.create(baseUrl);
        if (!"https".equalsIgnoreCase(uri.getScheme())) {
            throw new IllegalStateException("Evidence review base URL must use HTTPS");
        }
        if (uri.getUserInfo() != null) {
            throw new IllegalStateException("Evidence review base URL must not contain userinfo");
        }
        if (!"api.deepinfra.com".equalsIgnoreCase(uri.getHost())) {
            throw new IllegalStateException("Evidence review host must be api.deepinfra.com");
        }
        return uri;
    }
}