package com.factory.central.batchai.service;

import com.factory.central.batchai.web.dto.BatchPhaseSummaryDtos.LogbookReadingSnapshotDto;
import com.factory.central.batchai.web.dto.BatchPhaseSummaryDtos.PhaseCommandStatsDto;
import com.factory.central.batchai.web.dto.BatchPhaseSummaryDtos.TagPhaseTelemetryStatsDto;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

@Component
public class BatchPhaseSummaryJsonMapper {

    private static final TypeReference<Map<String, TagPhaseTelemetryStatsDto>> TELEMETRY_TYPE =
            new TypeReference<>() {};
    private static final TypeReference<PhaseCommandStatsDto> COMMAND_TYPE = new TypeReference<>() {};
    private static final TypeReference<List<LogbookReadingSnapshotDto>> LOGBOOK_TYPE = new TypeReference<>() {};

    private final ObjectMapper objectMapper;

    public BatchPhaseSummaryJsonMapper(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    public String writeTelemetry(Map<String, TagPhaseTelemetryStatsDto> stats) {
        return write(stats);
    }

    public String writeCommands(PhaseCommandStatsDto stats) {
        return write(stats);
    }

    public String writeLogbook(List<LogbookReadingSnapshotDto> readings) {
        return write(readings);
    }

    public Map<String, TagPhaseTelemetryStatsDto> readTelemetry(String json) {
        return read(json, TELEMETRY_TYPE);
    }

    public PhaseCommandStatsDto readCommands(String json) {
        return read(json, COMMAND_TYPE);
    }

    public List<LogbookReadingSnapshotDto> readLogbook(String json) {
        List<LogbookReadingSnapshotDto> list = read(json, LOGBOOK_TYPE);
        return list == null ? List.of() : list;
    }

    private <T> T read(String json, TypeReference<T> type) {
        if (json == null || json.isBlank()) {
            return null;
        }
        try {
            return objectMapper.readValue(json, type);
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to deserialize batch phase summary JSON", ex);
        }
    }

    private String write(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to serialize batch phase summary JSON", ex);
        }
    }
}