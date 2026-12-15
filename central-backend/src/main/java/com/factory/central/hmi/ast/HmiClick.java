package com.factory.central.hmi.ast;

import com.fasterxml.jackson.annotation.JsonSubTypes;
import com.fasterxml.jackson.annotation.JsonTypeInfo;

@JsonTypeInfo(use = JsonTypeInfo.Id.NAME, include = JsonTypeInfo.As.EXISTING_PROPERTY, property = "type", visible = true)
@JsonSubTypes({
    @JsonSubTypes.Type(value = ClickNone.class, name = "NONE"),
    @JsonSubTypes.Type(value = ClickOpenWriteModal.class, name = "OPEN_WRITE_MODAL"),
    @JsonSubTypes.Type(value = ClickNavigateScreen.class, name = "NAVIGATE_SCREEN"),
    @JsonSubTypes.Type(value = ClickOpenTagTrend.class, name = "OPEN_TAG_TREND")
})
public sealed interface HmiClick permits ClickNone, ClickOpenWriteModal, ClickNavigateScreen, ClickOpenTagTrend {}