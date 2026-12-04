package com.factory.central.batchai.service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;

@Component
public class PiiSanitizer {

    private static final Pattern EMAIL = Pattern.compile("[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}");
    private static final Pattern ACTOR_TOKEN = Pattern.compile("(?i)actor\\s*:\\s*[^\\s,;]+");
    private static final Pattern PHONE = Pattern.compile("\\b\\d{3}[-.]?\\d{3}[-.]?\\d{4}\\b");

    public String scrubText(String input) {
        if (input == null || input.isBlank()) {
            return input;
        }
        String scrubbed = EMAIL.matcher(input).replaceAll("[REDACTED]");
        scrubbed = ACTOR_TOKEN.matcher(scrubbed).replaceAll("actor:[REDACTED]");
        scrubbed = PHONE.matcher(scrubbed).replaceAll("[REDACTED]");
        return scrubbed;
    }

    public Map<String, Object> scrubMap(Map<String, Object> input) {
        if (input == null || input.isEmpty()) {
            return Map.of();
        }
        Map<String, Object> copy = new LinkedHashMap<>();
        for (Map.Entry<String, Object> entry : input.entrySet()) {
            copy.put(entry.getKey(), scrubValue(entry.getValue()));
        }
        return Map.copyOf(copy);
    }

    private Object scrubValue(Object value) {
        if (value instanceof String text) {
            return scrubText(text);
        }
        if (value instanceof Map<?, ?> map) {
            Map<String, Object> nested = new LinkedHashMap<>();
            for (Map.Entry<?, ?> entry : map.entrySet()) {
                nested.put(String.valueOf(entry.getKey()), scrubValue(entry.getValue()));
            }
            return Map.copyOf(nested);
        }
        if (value instanceof List<?> list) {
            List<Object> nested = new ArrayList<>(list.size());
            for (Object item : list) {
                nested.add(scrubValue(item));
            }
            return List.copyOf(nested);
        }
        return value;
    }

    public String nullableScrub(String input) {
        return input == null ? null : scrubText(input);
    }

    public String normalizedTagCode(String tagCode) {
        return tagCode == null ? null : tagCode.trim().toUpperCase(Locale.ROOT);
    }
}