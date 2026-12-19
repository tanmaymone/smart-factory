package com.factory.central.registry;

public final class RegistryErrorCode {

    public static final String VALIDATION_FAILED = "VALIDATION_FAILED";
    public static final String INVALID_PARAMETER = "INVALID_PARAMETER";
    public static final String INVALID_BOUNDS = "INVALID_BOUNDS";
    public static final String IDENTITY_IMMUTABLE = "IDENTITY_IMMUTABLE";
    public static final String TAG_NOT_FOUND = "TAG_NOT_FOUND";
    public static final String SITE_NOT_FOUND = "SITE_NOT_FOUND";
    public static final String LINE_NOT_FOUND = "LINE_NOT_FOUND";
    public static final String TAG_CODE_EXISTS = "TAG_CODE_EXISTS";
    public static final String REGISTRY_NOT_DRAFT = "REGISTRY_NOT_DRAFT";
    public static final String EDGE_ONLINE = "EDGE_ONLINE";
    public static final String LOGBOOK_HISTORY_EXISTS = "LOGBOOK_HISTORY_EXISTS";
    public static final String BATCH_HISTORY_EXISTS = "BATCH_HISTORY_EXISTS";
    public static final String QUERY_TIMEOUT = "QUERY_TIMEOUT";

    private RegistryErrorCode() {}
}
