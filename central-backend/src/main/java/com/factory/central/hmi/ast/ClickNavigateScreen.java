package com.factory.central.hmi.ast;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonProperty;

public record ClickNavigateScreen(String type, String screenCode) implements HmiClick {

    public ClickNavigateScreen(String screenCode) {
        this("NAVIGATE_SCREEN", screenCode);
    }

    @JsonCreator
    public static ClickNavigateScreen fromJson(
            @JsonProperty(value = "type", required = false) String type, @JsonProperty("screenCode") String screenCode) {
        return new ClickNavigateScreen(type == null ? "NAVIGATE_SCREEN" : type, screenCode);
    }
}