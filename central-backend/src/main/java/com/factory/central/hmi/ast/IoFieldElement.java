package com.factory.central.hmi.ast;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.databind.annotation.JsonDeserialize;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.List;

@JsonDeserialize(using = IoFieldElementJsonDeserializer.class)
public record IoFieldElement(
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
        String tagCode,
        Integer fractionDigits,
        Boolean showUnit)
        implements HmiElement {

    @JsonCreator
    public static IoFieldElement fromJson(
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
            @JsonProperty("tagCode") String tagCode,
            @JsonProperty(value = "fractionDigits", required = false) Integer fractionDigits,
            @JsonProperty(value = "showUnit", required = false) Boolean showUnit) {
        return new IoFieldElement(
                type == null ? "IO_FIELD" : type,
                id,
                x,
                y,
                width,
                height,
                z,
                click == null ? new ClickNone() : click,
                rules == null ? List.of() : rules,
                groupId,
                tagCode,
                fractionDigits,
                showUnit);
    }
}