package com.factory.central.batchai.domain;

public final class BatchAiErrorCode {

    public static final String VALIDATION_FAILED = "VALIDATION_FAILED";
    public static final String INVALID_PARAMETER = "INVALID_PARAMETER";
    public static final String UNAUTHENTICATED = "UNAUTHENTICATED";
    public static final String FORBIDDEN = "FORBIDDEN";
    public static final String BATCH_NOT_FOUND = "BATCH_NOT_FOUND";
    public static final String RECIPE_VERSION_NOT_FOUND = "RECIPE_VERSION_NOT_FOUND";
    public static final String PHASE_NOT_FOUND = "PHASE_NOT_FOUND";
    public static final String GOLDEN_PROFILE_NOT_FOUND = "GOLDEN_PROFILE_NOT_FOUND";
    public static final String NO_ACTIVE_GOLDEN_PROFILE = "NO_ACTIVE_GOLDEN_PROFILE";
    public static final String GOLDEN_PROFILE_NAME_EXISTS = "GOLDEN_PROFILE_NAME_EXISTS";
    public static final String GOLDEN_PROFILE_ACTIVE_CONFLICT = "GOLDEN_PROFILE_ACTIVE_CONFLICT";
    public static final String BATCH_NOT_ACTIVE_FOR_DRIFT = "BATCH_NOT_ACTIVE_FOR_DRIFT";
    public static final String BATCH_NOT_STARTED = "BATCH_NOT_STARTED";
    public static final String GOLDEN_SOURCE_BATCH_INVALID = "GOLDEN_SOURCE_BATCH_INVALID";
    public static final String GOLDEN_SOURCE_BATCH_LIMIT_EXCEEDED = "GOLDEN_SOURCE_BATCH_LIMIT_EXCEEDED";
    public static final String EXTRACTION_ROW_LIMIT_EXCEEDED = "EXTRACTION_ROW_LIMIT_EXCEEDED";

    private BatchAiErrorCode() {}
}