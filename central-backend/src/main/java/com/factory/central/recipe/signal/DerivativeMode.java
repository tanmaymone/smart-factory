package com.factory.central.recipe.signal;

public enum DerivativeMode {
    QUADRATIC,
    LINEAR;

    public static DerivativeMode fromConfig(String value) {
        if (value != null && "LINEAR".equalsIgnoreCase(value.trim())) {
            return LINEAR;
        }
        return QUADRATIC;
    }
}