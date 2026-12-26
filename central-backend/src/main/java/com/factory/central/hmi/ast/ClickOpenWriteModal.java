package com.factory.central.hmi.ast;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonProperty;

public record ClickOpenWriteModal(String type, String tagCode, Double presetValue) implements HmiClick {

    public ClickOpenWriteModal(String tagCode, Double presetValue) {
        this("OPEN_WRITE_MODAL", tagCode, presetValue);
    }

    @JsonCreator
    public static ClickOpenWriteModal fromJson(
            @JsonProperty(value = "type", required = false) String type,
            @JsonProperty("tagCode") String tagCode,
            @JsonProperty(value = "presetValue", required = false) Double presetValue) {
        return new ClickOpenWriteModal(type == null ? "OPEN_WRITE_MODAL" : type, tagCode, presetValue);
    }
}