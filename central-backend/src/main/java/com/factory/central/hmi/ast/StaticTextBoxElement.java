package com.factory.central.hmi.ast;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.databind.annotation.JsonDeserialize;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.List;

@JsonDeserialize(using = StaticTextBoxElementJsonDeserializer.class)
public record StaticTextBoxElement(
        String type,
        String id,
        Integer x,
        Integer y,
        Integer width,
        Integer height,
        Integer z,
        HmiClick click,
        List<HmiAnimRule> rules,
        String text)
        implements HmiElement {

    @JsonCreator
    public static StaticTextBoxElement fromJson(
            @JsonProperty(value = "type", required = false) String type,
            @JsonProperty("id") String id,
            @JsonProperty(value = "x", required = false) Integer x,
            @JsonProperty(value = "y", required = false) Integer y,
            @JsonProperty(value = "width", required = false) Integer width,
            @JsonProperty(value = "height", required = false) Integer height,
            @JsonProperty(value = "z", required = false) Integer z,
            @JsonProperty(value = "click", required = false) HmiClick click,
            @JsonProperty(value = "rules", required = false) List<HmiAnimRule> rules,
            @JsonProperty("text") String text) {
        return new StaticTextBoxElement(
                type == null ? "STATIC_TEXT_BOX" : type,
                id,
                x,
                y,
                width,
                height,
                z,
                click == null ? new ClickNone() : click,
                rules == null ? List.of() : rules,
                text);
    }
}