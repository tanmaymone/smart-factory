const CODE_COPY: Record<string, string> = {
  VALIDATION_FAILED: "Check required fields and try again.",
  INVALID_PARAMETER: "One of the request parameters is invalid.",
  LINE_NOT_FOUND: "Line not found in the registry.",
  RECIPE_NOT_FOUND: "Recipe not found.",
  RECIPE_VERSION_NOT_FOUND: "Recipe version not found.",
  RECIPE_CODE_EXISTS: "A recipe with this code already exists on the line.",
  RECIPE_VERSION_NUMBER_EXISTS: "Version number conflict — refresh and retry.",
  RECIPE_DRAFT_EXISTS: "This recipe already has a draft version.",
  RECIPE_APPROVED_EXISTS: "Archive the approved version before creating a new draft.",
  RECIPE_VERSION_IMMUTABLE: "This version cannot be changed.",
  RECIPE_VERSION_NOT_DRAFT: "Only draft versions can be edited.",
  RECIPE_VERSION_ALREADY_ARCHIVED: "This version is already archived.",
  RECIPE_NOT_APPROVED: "Go Live requires an approved version.",
  RECIPE_ALREADY_LIVE: "Recipe is already Live.",
  RECIPE_NOT_LIVE: "Recipe is not Live.",
  SELF_APPROVAL_FORBIDDEN: "A different approver must approve this draft.",
  INVALID_CONDITION_AST: "Fix the trigger condition before saving or approving.",
  INVALID_ACTION: "Fix the write action before saving or approving.",
  LINE_NOT_ACTIVE: "Line must be ACTIVE to go Live.",
  TAG_NOT_ACTIVE: "A referenced tag is not ACTIVE.",
  TAG_NOT_WRITABLE: "Target tag is not writable.",
  CRITICAL_TAG_AUTO_FORBIDDEN: "Critical tags cannot be auto-written by Live recipes.",
  RECIPE_LINE_MISMATCH: "Version belongs to another recipe or line.",
  TRACKED_TAG_LIMIT_EXCEEDED: "Too many tracked tags for Live recipes on this line.",
  ACTION_VALUE_OUT_OF_BOUNDS: "Target value is outside tag min/max bounds.",
  QUERY_TIMEOUT: "Request timed out — try again.",
};

export function recipeErrorBannerText(input: {
  code: string;
  message: string;
}): string {
  const hint = CODE_COPY[input.code];
  if (hint && input.message.trim()) {
    return `${input.message} ${hint}`;
  }
  if (hint) return hint;
  return input.message.trim() || "Recipe request failed.";
}