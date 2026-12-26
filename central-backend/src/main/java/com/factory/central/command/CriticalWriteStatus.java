package com.factory.central.command;

public enum CriticalWriteStatus {
    PENDING,
    APPROVED,
    REJECTED,
    REJECTED_VALIDATION,
    REJECTED_INTERLOCK,
    EXPIRED;

    public String asString() {
        return name();
    }

    public static CriticalWriteStatus fromString(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new IllegalArgumentException("status required");
        }
        return CriticalWriteStatus.valueOf(raw.trim().toUpperCase());
    }
}