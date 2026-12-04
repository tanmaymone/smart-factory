package com.factory.central.command;

public enum CommandOriginType {
    OPERATOR,
    RECIPE_PROPOSED,
    RECIPE_AUTO,
    AI_ASSISTED;

    public String asString() {
        return name();
    }

    public static CommandOriginType fromString(String value) {
        if (value == null || value.isBlank()) {
            return OPERATOR;
        }
        return CommandOriginType.valueOf(value.trim().toUpperCase());
    }
}