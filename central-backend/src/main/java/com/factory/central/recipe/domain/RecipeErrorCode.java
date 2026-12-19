package com.factory.central.recipe.domain;

public final class RecipeErrorCode {

    public static final String VALIDATION_FAILED = "VALIDATION_FAILED";
    public static final String INVALID_PARAMETER = "INVALID_PARAMETER";
    public static final String LINE_NOT_FOUND = "LINE_NOT_FOUND";
    public static final String TAG_NOT_FOUND = "TAG_NOT_FOUND";
    public static final String LINE_PROFILE_NOT_FOUND = "LINE_PROFILE_NOT_FOUND";
    public static final String TAG_SEMANTICS_NOT_FOUND = "TAG_SEMANTICS_NOT_FOUND";
    public static final String RECIPE_NOT_FOUND = "RECIPE_NOT_FOUND";
    public static final String RECIPE_VERSION_NOT_FOUND = "RECIPE_VERSION_NOT_FOUND";
    public static final String RECIPE_PHASE_NOT_FOUND = "RECIPE_PHASE_NOT_FOUND";
    public static final String BATCH_RUN_NOT_FOUND = "BATCH_RUN_NOT_FOUND";
    public static final String RECIPE_CODE_EXISTS = "RECIPE_CODE_EXISTS";
    public static final String RECIPE_VERSION_IMMUTABLE = "RECIPE_VERSION_IMMUTABLE";
    public static final String RECIPE_VERSION_NOT_DRAFT = "RECIPE_VERSION_NOT_DRAFT";
    public static final String RECIPE_VERSION_ALREADY_ARCHIVED = "RECIPE_VERSION_ALREADY_ARCHIVED";
    public static final String RECIPE_VERSION_NUMBER_EXISTS = "RECIPE_VERSION_NUMBER_EXISTS";
    public static final String DUPLICATE_PHASE_ORDER = "DUPLICATE_PHASE_ORDER";
    public static final String DUPLICATE_PHASE_CODE = "DUPLICATE_PHASE_CODE";
    public static final String ACTIVE_BATCH_ALREADY_EXISTS = "ACTIVE_BATCH_ALREADY_EXISTS";
    public static final String BATCH_CODE_EXISTS = "BATCH_CODE_EXISTS";
    public static final String INVALID_BATCH_STATE_TRANSITION = "INVALID_BATCH_STATE_TRANSITION";
    public static final String SEMANTICS_IMPORT_TOO_LARGE = "SEMANTICS_IMPORT_TOO_LARGE";
    public static final String SEMANTICS_IMPORT_ROW_LIMIT_EXCEEDED = "SEMANTICS_IMPORT_ROW_LIMIT_EXCEEDED";
    public static final String SEMANTICS_IMPORT_INVALID_CSV = "SEMANTICS_IMPORT_INVALID_CSV";
    public static final String SELF_APPROVAL_FORBIDDEN = "SELF_APPROVAL_FORBIDDEN";
    public static final String EQUIPMENT_NOT_FOUND = "EQUIPMENT_NOT_FOUND";
    public static final String EQUIPMENT_SCOPE_MISMATCH = "EQUIPMENT_SCOPE_MISMATCH";
    public static final String INVALID_TARGET_TAG = "INVALID_TARGET_TAG";
    public static final String INVALID_MANIPULATED_TAG = "INVALID_MANIPULATED_TAG";
    public static final String INVALID_SETPOINT_TAG = "INVALID_SETPOINT_TAG";
    public static final String RECIPE_VERSION_NO_PHASES = "RECIPE_VERSION_NO_PHASES";
    public static final String RECIPE_VERSION_NOT_APPROVED = "RECIPE_VERSION_NOT_APPROVED";
    public static final String RECIPE_LINE_MISMATCH = "RECIPE_LINE_MISMATCH";
    public static final String LINE_NOT_ACTIVE = "LINE_NOT_ACTIVE";
    public static final String TAG_NOT_ACTIVE = "TAG_NOT_ACTIVE";
    public static final String INVALID_PHASE_TRANSITION = "INVALID_PHASE_TRANSITION";
    public static final String RULE_NOT_FOUND = "RULE_NOT_FOUND";
    public static final String RULE_KEY_EXISTS = "RULE_KEY_EXISTS";
    public static final String PHASE_REFERENCED_BY_RULES = "PHASE_REFERENCED_BY_RULES";
    public static final String INVALID_RULE_AST = "INVALID_RULE_AST";
    public static final String INVALID_RULE_ACTION = "INVALID_RULE_ACTION";
    public static final String RULE_OWNER_REQUIRED = "RULE_OWNER_REQUIRED";
    public static final String RULE_OWNER_NOT_FOUND = "RULE_OWNER_NOT_FOUND";
    public static final String RULE_TAG_NOT_FOUND = "RULE_TAG_NOT_FOUND";
    public static final String TAG_NOT_IN_PHASE_ALLOWED_MANIPULATED_TAGS =
            "TAG_NOT_IN_PHASE_ALLOWED_MANIPULATED_TAGS";
    public static final String RULE_LIMIT_EXCEEDED = "RULE_LIMIT_EXCEEDED";
    public static final String AUTO_COMMAND_NOT_ALLOWED = "AUTO_COMMAND_NOT_ALLOWED";
    public static final String PROPOSAL_NOT_FOUND = "PROPOSAL_NOT_FOUND";
    public static final String PROPOSAL_NOT_PENDING = "PROPOSAL_NOT_PENDING";
    public static final String PROPOSAL_EXPIRED = "PROPOSAL_EXPIRED";
    public static final String PROPOSAL_MISMATCH = "PROPOSAL_MISMATCH";
    public static final String LINE_AUTOMATION_POLICY_NOT_FOUND = "LINE_AUTOMATION_POLICY_NOT_FOUND";
    public static final String BACKTEST_BATCH_NOT_COMPLETED = "BACKTEST_BATCH_NOT_COMPLETED";
    public static final String BACKTEST_INVALID_BATCH_WINDOW = "BACKTEST_INVALID_BATCH_WINDOW";
    public static final String BACKTEST_WINDOW_TOO_LARGE = "BACKTEST_WINDOW_TOO_LARGE";
    public static final String RECIPE_DEMO_SEED_DISABLED = "RECIPE_DEMO_SEED_DISABLED";
    public static final String RECIPE_DEMO_SEED_INSUFFICIENT_TAGS = "RECIPE_DEMO_SEED_INSUFFICIENT_TAGS";
    public static final String AUTO_MODE_REQUIRES_PROMOTION = "AUTO_MODE_REQUIRES_PROMOTION";
    public static final String PROOF_STEP_REQUIRED = "PROOF_STEP_REQUIRED";
    public static final String RECIPE_RULE_CONCURRENT_MODIFICATION = "RECIPE_RULE_CONCURRENT_MODIFICATION";
    public static final String QUICK_RULE_TARGET_NOT_WRITABLE = "QUICK_RULE_TARGET_NOT_WRITABLE";
    public static final String QUICK_RULE_CODE_TAKEN = "QUICK_RULE_CODE_TAKEN";
    public static final String QUICK_RULE_DRAFT_PENDING = "QUICK_RULE_DRAFT_PENDING";
    public static final String QUERY_TIMEOUT = "QUERY_TIMEOUT";

    private RecipeErrorCode() {}
}