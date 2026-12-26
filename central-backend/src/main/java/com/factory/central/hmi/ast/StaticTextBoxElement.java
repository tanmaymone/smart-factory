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
        String groupId,
        String text,
        Integer fontSizePx)
        implements HmiElement {

    public StaticTextBoxElement {
        if (type == null) {
            type = "STATIC_TEXT_BOX";
        }
        if (click == null) {
            click = new ClickNone();
        }
        if (rules == null) {
            rules = List.of();
        }
    }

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
            @JsonProperty(value = "groupId", required = false) String groupId,
            @JsonProperty("text") String text,
            @JsonProperty(value = "fontSizePx", required = false) Integer fontSizePx) {
        return new StaticTextBoxElement(
                type,
                id,
                x,
                y,
                width,
                height,
                z,
                click,
                rules,
                groupId,
                text,
                fontSizePx);
    }
}