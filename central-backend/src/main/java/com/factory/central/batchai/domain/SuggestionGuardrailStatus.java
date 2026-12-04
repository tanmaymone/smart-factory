package com.factory.central.batchai.domain;

public enum SuggestionGuardrailStatus {
    PASSED,
    PARTIAL_BLOCKED,
    BLOCKED_BY_GUARDRAIL,
    DIAGNOSTIC_ONLY
}