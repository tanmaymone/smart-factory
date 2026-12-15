package com.factory.central.hmi.ast;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.List;

public record PipeElement(
        @JsonProperty(value = "type", required = false) String type,
        @JsonProperty("id") String id,
        @JsonProperty(value = "x", required = false) Integer x,
        @JsonProperty(value = "y", required = false) Integer y,
        @JsonProperty(value = "width", required = false) Integer width,
        @JsonProperty(value = "height", required = false) Integer height,
        @JsonProperty(value = "z", required = false) Integer z,
        @JsonProperty(value = "click", required = false) HmiClick click,
        @JsonProperty(value = "rules", required = false) List<HmiAnimRule> rules,
        @JsonProperty("orientation") String orientation,
        @JsonProperty(value = "flowTagCode", required = false) String flowTagCode)
        implements HmiElement {
    public PipeElement {
        if (type == null) {
            type = "PIPE";
        }
        if (rules == null) {
            rules = List.of();
        }
        if (click == null) {
            click = new ClickNone();
        }
    }
}