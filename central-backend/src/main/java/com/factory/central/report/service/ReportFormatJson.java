package com.factory.central.report.service;

import com.factory.central.report.web.dto.ReportWebDtos.FormatConfig;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Component;

@Component
public class ReportFormatJson {

    private final ObjectMapper mapper;

    public ReportFormatJson(ObjectMapper mapper) {
        this.mapper = mapper;
    }

    public String write(FormatConfig config) {
        try {
            return mapper.writeValueAsString(config);
        } catch (JsonProcessingException ex) {
            throw new IllegalArgumentException("invalid format config", ex);
        }
    }

    public FormatConfig read(String json) {
        try {
            return mapper.readValue(json, FormatConfig.class);
        } catch (JsonProcessingException ex) {
            throw new IllegalArgumentException("invalid format config json", ex);
        }
    }
}