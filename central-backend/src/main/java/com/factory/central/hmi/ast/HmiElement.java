package com.factory.central.hmi.ast;

import com.fasterxml.jackson.annotation.JsonSubTypes;
import com.fasterxml.jackson.annotation.JsonTypeInfo;
import java.util.List;

@JsonTypeInfo(use = JsonTypeInfo.Id.NAME, include = JsonTypeInfo.As.EXISTING_PROPERTY, property = "type", visible = true)
@JsonSubTypes({
    @JsonSubTypes.Type(value = IoFieldElement.class, name = "IO_FIELD"),
    @JsonSubTypes.Type(value = TankLevelElement.class, name = "TANK_LEVEL"),
    @JsonSubTypes.Type(value = SymbolElement.class, name = "SYMBOL"),
    @JsonSubTypes.Type(value = PipeElement.class, name = "PIPE"),
    @JsonSubTypes.Type(value = StatusLampElement.class, name = "STATUS_LAMP"),
    @JsonSubTypes.Type(value = ActionButtonElement.class, name = "ACTION_BUTTON"),
    @JsonSubTypes.Type(value = MiniSparklineElement.class, name = "MINI_SPARKLINE"),
    @JsonSubTypes.Type(value = StaticTextBoxElement.class, name = "STATIC_TEXT_BOX"),
    @JsonSubTypes.Type(value = WriteFieldElement.class, name = "WRITE_FIELD")
})
public sealed interface HmiElement
        permits IoFieldElement,
                TankLevelElement,
                SymbolElement,
                PipeElement,
                StatusLampElement,
                ActionButtonElement,
                MiniSparklineElement,
                StaticTextBoxElement,
                WriteFieldElement {

    String type();

    String id();

    Integer x();

    Integer y();

    Integer width();

    Integer height();

    Integer z();

    HmiClick click();

    List<HmiAnimRule> rules();

    String groupId();

    default HmiGeometry geometry() {
        return new HmiGeometry(id(), x(), y(), width(), height(), z());
    }
}