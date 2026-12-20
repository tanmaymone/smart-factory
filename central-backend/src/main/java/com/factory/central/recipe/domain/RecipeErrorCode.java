package com.factory.central.recipe.domain;

public final class RecipeErrorCode {

    public static final String VALIDATION_FAILED = "VALIDATION_FAILED";
    public static final String INVALID_PARAMETER = "INVALID_PARAMETER";
    public static final String LINE_NOT_FOUND = "LINE_NOT_FOUND";
    public static final String RECIPE_NOT_FOUND = "RECIPE_NOT_FOUND";
    public static final String RECIPE_VERSION_NOT_FOUND = "RECIPE_VERSION_NOT_FOUND";
    public static final String RECIPE_CODE_EXISTS = "RECIPE_CODE_EXISTS";
    public static final String RECIPE_VERSION_NUMBER_EXISTS = "RECIPE_VERSION_NUMBER_EXISTS";
    public static final String RECIPE_DRAFT_EXISTS = "RECIPE_DRAFT_EXISTS";
    public static final String RECIPE_APPROVED_EXISTS = "RECIPE_APPROVED_EXISTS";
    public static final String RECIPE_VERSION_IMMUTABLE = "RECIPE_VERSION_IMMUTABLE";
    public static final String RECIPE_VERSION_NOT_DRAFT = "RECIPE_VERSION_NOT_DRAFT";
    public static final String RECIPE_VERSION_ALREADY_ARCHIVED = "RECIPE_VERSION_ALREADY_ARCHIVED";
    public static final String RECIPE_NOT_APPROVED = "RECIPE_NOT_APPROVED";
    public static final String RECIPE_ALREADY_LIVE = "RECIPE_ALREADY_LIVE";
    public static final String RECIPE_NOT_LIVE = "RECIPE_NOT_LIVE";
    public static final String SELF_APPROVAL_FORBIDDEN = "SELF_APPROVAL_FORBIDDEN";
    public static final String INVALID_CONDITION_AST = "INVALID_CONDITION_AST";
    public static final String INVALID_ACTION = "INVALID_ACTION";
    public static final String LINE_NOT_ACTIVE = "LINE_NOT_ACTIVE";
    public static final String TAG_NOT_ACTIVE = "TAG_NOT_ACTIVE";
    public static final String TAG_NOT_WRITABLE = "TAG_NOT_WRITABLE";
    public static final String CRITICAL_TAG_AUTO_FORBIDDEN = "CRITICAL_TAG_AUTO_FORBIDDEN";
    public static final String RECIPE_LINE_MISMATCH = "RECIPE_LINE_MISMATCH";
    public static final String TRACKED_TAG_LIMIT_EXCEEDED = "TRACKED_TAG_LIMIT_EXCEEDED";
    public static final String ACTION_VALUE_OUT_OF_BOUNDS = "ACTION_VALUE_OUT_OF_BOUNDS";
    public static final String QUERY_TIMEOUT = "QUERY_TIMEOUT";

    private RecipeErrorCode() {}
}
