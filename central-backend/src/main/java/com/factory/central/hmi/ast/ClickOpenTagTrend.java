package com.factory.central.hmi.ast;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonProperty;

public record ClickOpenTagTrend(String type, String tagCode) implements HmiClick {

    public ClickOpenTagTrend(String tagCode) {
        this("OPEN_TAG_TREND", tagCode);
    }

    @JsonCreator
    public static ClickOpenTagTrend fromJson(
            @JsonProperty(value = "type", required = false) String type, @JsonProperty("tagCode") String tagCode) {
        return new ClickOpenTagTrend(type == null ? "OPEN_TAG_TREND" : type, tagCode);
    }
}