package com.factory.central.command;

public final class CommandErrorCode {

    public static final String VALIDATION_FAILED = "VALIDATION_FAILED";
    public static final String TAG_NOT_FOUND = "TAG_NOT_FOUND";
    public static final String TAG_NOT_WRITABLE = "TAG_NOT_WRITABLE";
    public static final String TAG_NOT_ACTIVE = "TAG_NOT_ACTIVE";
    public static final String NODE_TYPE_MISMATCH = "NODE_TYPE_MISMATCH";
    public static final String NODE_NOT_WRITABLE = "NODE_NOT_WRITABLE";
    public static final String INVALID_VALUE = "INVALID_VALUE";
    public static final String TARGET_OUT_OF_RANGE = "TARGET_OUT_OF_RANGE";
    public static final String TAG_BOUNDS_MISCONFIGURED = "TAG_BOUNDS_MISCONFIGURED";
    public static final String INTERLOCK_REJECTED = "INTERLOCK_REJECTED";
    public static final String MQTT_PUBLISH_FAILED = "MQTT_PUBLISH_FAILED";
    public static final String INVALID_PARAMETER = "INVALID_PARAMETER";
    public static final String PROPOSAL_NOT_FOUND = "PROPOSAL_NOT_FOUND";
    public static final String PROPOSAL_NOT_PENDING = "PROPOSAL_NOT_PENDING";
    public static final String PROPOSAL_EXPIRED = "PROPOSAL_EXPIRED";
    public static final String PROPOSAL_MISMATCH = "PROPOSAL_MISMATCH";
    public static final String AI_SUGGESTION_NOT_FOUND = "AI_SUGGESTION_NOT_FOUND";
    public static final String AI_SUGGESTION_NOT_PENDING = "AI_SUGGESTION_NOT_PENDING";
    public static final String AI_SUGGESTION_EXPIRED = "AI_SUGGESTION_EXPIRED";
    public static final String AI_SUGGESTION_MISMATCH = "AI_SUGGESTION_MISMATCH";
    public static final String AI_SUGGESTION_GUARDRAIL_BLOCKED = "AI_SUGGESTION_GUARDRAIL_BLOCKED";
    public static final String BATCH_NOT_ACTIVE_FOR_AI = "BATCH_NOT_ACTIVE_FOR_AI";

    public static final String APPROVAL_SELF_REVIEW_FORBIDDEN = "APPROVAL_SELF_REVIEW_FORBIDDEN";
    public static final String APPROVAL_NOT_FOUND = "APPROVAL_NOT_FOUND";
    public static final String APPROVAL_NOT_PENDING = "APPROVAL_NOT_PENDING";
    public static final String APPROVAL_ALREADY_PENDING = "APPROVAL_ALREADY_PENDING";
    public static final String APPROVAL_REASON_REQUIRED = "APPROVAL_REASON_REQUIRED";
    public static final String CRITICAL_TAG_AUTO_FORBIDDEN = "CRITICAL_TAG_AUTO_FORBIDDEN";
    public static final String COMMAND_AUDIT_IMMUTABLE = "COMMAND_AUDIT_IMMUTABLE";
    public static final String QUERY_TIMEOUT = "QUERY_TIMEOUT";

    private CommandErrorCode() {}
}
