package com.factory.central.hmi.ast;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonProperty;

public record ClickNone(String type) implements HmiClick {

    public ClickNone() {
        this("NONE");
    }

    @JsonCreator
    public static ClickNone fromJson(@JsonProperty(value = "type", required = false) String type) {
        return new ClickNone(type == null ? "NONE" : type);
    }
}