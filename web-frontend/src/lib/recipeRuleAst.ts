import type {
  ComparisonOperator,
  RecipeFieldErrorDetail,
  RuleAction,
  RuleCondition,
  SignalMetric,
} from "@/lib/recipeTypes";

export const MAX_GROUP_CHILDREN = 16;
export const MAX_NESTING_DEPTH = 4;

export function isGroupCondition(
  node: RuleCondition,
): node is Extract<RuleCondition, { type: "ALL" | "ANY" }> {
  return node.type === "ALL" || node.type === "ANY";
}

export function isPredicateCondition(
  node: RuleCondition,
): node is Extract<RuleCondition, { type: "PREDICATE" }> {
  return node.type === "PREDICATE";
}

export function createGroupCondition(type: "ALL" | "ANY"): RuleCondition {
  return { type, conditions: [createPredicateCondition()] };
}

/** Wrap legacy root PREDICATE nodes so the group editor can add/remove siblings. */
export function normalizeConditionForEdit(
  condition: RuleCondition | null | undefined,
): RuleCondition {
  if (condition == null) return createGroupCondition("ALL");
  if (isPredicateCondition(condition)) {
    return { type: "ALL", conditions: [condition] };
  }
  return condition;
}

export function createPredicateCondition(): RuleCondition {
  return {
    type: "PREDICATE",
    metric: "VALUE",
    tagCode: "",
    operator: "GT",
    threshold: 0,
    low: null,
    high: null,
    minR2: null,
  };
}

export function createDefaultAction(): RuleAction {
  return { targetTagCode: "", targetValue: 0, maxDeltaPerCommand: null };
}

function fieldError(field: string, message: string): RecipeFieldErrorDetail {
  return { field, message };
}

export function validateRuleCondition(
  condition: RuleCondition,
): RecipeFieldErrorDetail[] {
  const errors: RecipeFieldErrorDetail[] = [];
  validateNode(condition, 1, "condition", errors);
  return errors;
}

function validateNode(
  node: RuleCondition,
  depth: number,
  path: string,
  errors: RecipeFieldErrorDetail[],
) {
  if (depth > MAX_NESTING_DEPTH) {
    errors.push(fieldError(path, `nesting depth exceeds ${MAX_NESTING_DEPTH}`));
    return;
  }
  if (isGroupCondition(node)) {
    const children = node.conditions;
    if (!children?.length || children.length > MAX_GROUP_CHILDREN) {
      errors.push(
        fieldError(
          path,
          `group must have 1..${MAX_GROUP_CHILDREN} child conditions`,
        ),
      );
      return;
    }
    children.forEach((child, index) => {
      validateNode(child, depth + 1, `${path}.conditions[${index}]`, errors);
    });
    return;
  }
  if (!isPredicateCondition(node)) {
    errors.push(fieldError(path, "unknown condition node type"));
    return;
  }
  if (!node.tagCode?.trim()) {
    errors.push(fieldError(`${path}.tagCode`, "required"));
  }
  const rangeOps: ComparisonOperator[] = ["BETWEEN", "OUTSIDE"];
  if (rangeOps.includes(node.operator)) {
    if (node.low == null || node.high == null || !(node.low < node.high)) {
      errors.push(fieldError(`${path}`, "BETWEEN/OUTSIDE require low < high"));
    }
  } else if (node.threshold == null) {
    errors.push(fieldError(`${path}.threshold`, "required"));
  }
  if (node.metric === "D1" || node.metric === "D2") {
    if (node.minR2 != null && (node.minR2 < 0 || node.minR2 > 1)) {
      errors.push(fieldError(`${path}.minR2`, "must be between 0 and 1"));
    }
  } else if (node.minR2 != null) {
    errors.push(fieldError(`${path}.minR2`, "only allowed for D1/D2 metrics"));
  }
}

export function validateDwellCooldown(
  dwellSeconds: number,
  cooldownSeconds: number,
): RecipeFieldErrorDetail[] {
  const errors: RecipeFieldErrorDetail[] = [];
  if (!Number.isFinite(dwellSeconds) || dwellSeconds < 0) {
    errors.push(fieldError("dwellSeconds", "must be >= 0"));
  }
  if (!Number.isFinite(cooldownSeconds) || cooldownSeconds < 0) {
    errors.push(fieldError("cooldownSeconds", "must be >= 0"));
  }
  return errors;
}

export function validateRuleAction(action: RuleAction): RecipeFieldErrorDetail[] {
  const errors: RecipeFieldErrorDetail[] = [];
  if (!action.targetTagCode?.trim()) {
    errors.push(fieldError("action.targetTagCode", "required"));
  }
  if (action.targetValue == null || !Number.isFinite(action.targetValue)) {
    errors.push(fieldError("action.targetValue", "required finite number"));
  }
  if (
    action.maxDeltaPerCommand != null &&
    (!Number.isFinite(action.maxDeltaPerCommand) || action.maxDeltaPerCommand <= 0)
  ) {
    errors.push(fieldError("action.maxDeltaPerCommand", "must be positive when set"));
  }
  return errors;
}

const METRIC_LABEL: Record<SignalMetric, string> = {
  VALUE: "value",
  D1: "d1",
  D2: "d2",
};

export function summarizePredicate(
  node: Extract<RuleCondition, { type: "PREDICATE" }>,
): string {
  const metric = METRIC_LABEL[node.metric];
  const tag = node.tagCode?.trim() || "?";
  const op = node.operator;
  if (op === "BETWEEN" || op === "OUTSIDE") {
    return `${tag} ${metric} ${op} [${node.low}, ${node.high}]`;
  }
  return `${tag} ${metric} ${op} ${node.threshold}`;
}

export function summarizeRuleCondition(condition: RuleCondition): string {
  if (isPredicateCondition(condition)) {
    return summarizePredicate(condition);
  }
  const inner = condition.conditions.map(summarizeRuleCondition).join(` ${condition.type} `);
  return `(${inner})`;
}