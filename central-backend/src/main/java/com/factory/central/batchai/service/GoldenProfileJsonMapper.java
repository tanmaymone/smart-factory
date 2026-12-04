package com.factory.central.batchai.service;

import com.factory.central.batchai.web.dto.GoldenBatchProfileDtos.GoldenEnvelopesDto;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Component;

@Component
public class GoldenProfileJsonMapper {

    private final ObjectMapper objectMapper;

    public GoldenProfileJsonMapper(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    public String write(GoldenEnvelopesDto envelopes) {
        try {
            return objectMapper.writeValueAsString(envelopes);
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to serialize golden envelopes", ex);
        }
    }

    public GoldenEnvelopesDto read(String json) {
        try {
            return objectMapper.readValue(json, GoldenEnvelopesDto.class);
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to deserialize golden envelopes", ex);
        }
    }
}