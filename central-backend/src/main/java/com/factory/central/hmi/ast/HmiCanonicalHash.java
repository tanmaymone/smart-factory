package com.factory.central.hmi.ast;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.factory.central.hmi.persistence.HmiScreenRow;
import com.factory.central.hmi.persistence.HmiVersionRow;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

@Component
public class HmiCanonicalHash {

    private final ObjectMapper objectMapper;

    public HmiCanonicalHash() {
        this.objectMapper = new ObjectMapper();
    }

    public String compute(HmiScreenRow screen, HmiVersionRow version, List<HmiElement> elements) {
        Map<String, Object> root = new LinkedHashMap<>();
        root.put("screenId", screen.id().toString());
        root.put("siteId", screen.siteId());
        root.put("lineId", screen.lineId());
        root.put("screenCode", screen.screenCode());
        root.put("versionNumber", version.versionNumber());
        root.put("canvasWidth", version.canvasWidth());
        root.put("canvasHeight", version.canvasHeight());
        root.put("backgroundContentType", version.backgroundContentType());
        root.put("referencedTagCodes", version.referencedTagCodes());
        root.put("elements", canonicalElements(elements));
        try {
            String canonical = objectMapper.writeValueAsString(root);
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(canonical.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 unavailable", ex);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Canonical JSON failed", ex);
        }
    }

    private List<Map<String, Object>> canonicalElements(List<HmiElement> elements) {
        List<HmiElement> sorted = new ArrayList<>(elements == null ? List.of() : elements);
        sorted.sort(Comparator.comparing(HmiElement::id));
        List<Map<String, Object>> out = new ArrayList<>();
        for (HmiElement el : sorted) {
            out.add(elementMap(el));
        }
        return out;
    }

    private Map<String, Object> elementMap(HmiElement el) {
        try {
            @SuppressWarnings("unchecked")
            Map<String, Object> map = objectMapper.convertValue(el, Map.class);
            normalizeNumbers(map);
            return map;
        } catch (IllegalArgumentException ex) {
            throw new IllegalStateException("Element canonicalization failed", ex);
        }
    }

    @SuppressWarnings("unchecked")
    private void normalizeNumbers(Map<String, Object> map) {
        for (Map.Entry<String, Object> e : map.entrySet()) {
            Object v = e.getValue();
            if (v instanceof Double d) {
                e.setValue(new BigDecimal(d.toString()).stripTrailingZeros().toPlainString());
            } else if (v instanceof Float f) {
                e.setValue(new BigDecimal(f.toString()).stripTrailingZeros().toPlainString());
            } else if (v instanceof Map<?, ?> nested) {
                normalizeNumbers((Map<String, Object>) nested);
            } else if (v instanceof List<?> list) {
                for (Object item : list) {
                    if (item instanceof Map<?, ?> m) {
                        normalizeNumbers((Map<String, Object>) m);
                    }
                }
            }
        }
    }
}