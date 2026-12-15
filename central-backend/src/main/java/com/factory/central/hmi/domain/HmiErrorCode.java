package com.factory.central.hmi.domain;

public final class HmiErrorCode {

    private HmiErrorCode() {}

    public static final String VALIDATION_FAILED = "HMI_VALIDATION_FAILED";
    public static final String AST_INVALID = "HMI_AST_INVALID";
    public static final String UNKNOWN_WIDGET = "HMI_UNKNOWN_WIDGET";
    public static final String ELEMENT_CAP = "HMI_ELEMENT_CAP";
    public static final String LINE_NOT_FOUND = "HMI_LINE_NOT_FOUND";
    public static final String SCREEN_NOT_FOUND = "HMI_SCREEN_NOT_FOUND";
    public static final String VERSION_NOT_FOUND = "HMI_VERSION_NOT_FOUND";
    public static final String NO_PUBLISHED_VERSION = "HMI_NO_PUBLISHED_VERSION";
    public static final String BACKGROUND_NOT_FOUND = "HMI_BACKGROUND_NOT_FOUND";
    public static final String SCREEN_CODE_CONFLICT = "HMI_SCREEN_CODE_CONFLICT";
    public static final String DRAFT_EXISTS = "HMI_DRAFT_EXISTS";
    public static final String VERSION_CONFLICT = "HMI_VERSION_CONFLICT";
    public static final String VERSION_NOT_DRAFT = "HMI_VERSION_NOT_DRAFT";
    public static final String VERSION_IMMUTABLE = "HMI_VERSION_IMMUTABLE";
    public static final String SCREEN_HAS_HISTORY = "HMI_SCREEN_HAS_HISTORY";
    public static final String SCREEN_CAP = "HMI_SCREEN_CAP";
    public static final String TAG_NOT_FOUND = "HMI_TAG_NOT_FOUND";
    public static final String TAG_NOT_ACTIVE = "HMI_TAG_NOT_ACTIVE";
    public static final String TAG_NOT_WRITABLE = "HMI_TAG_NOT_WRITABLE";
    public static final String PRESET_OUT_OF_BOUNDS = "HMI_PRESET_OUT_OF_BOUNDS";
    public static final String NAVIGATE_TARGET_NOT_FOUND = "HMI_NAVIGATE_TARGET_NOT_FOUND";
    public static final String BACKGROUND_TOO_LARGE = "HMI_BACKGROUND_TOO_LARGE";
    public static final String BACKGROUND_UNSUPPORTED_MEDIA = "HMI_BACKGROUND_UNSUPPORTED_MEDIA";
}