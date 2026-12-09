import type {
  ComparisonOperator,
  RuleAction,
  RuleCondition,
  RuleExecutionMode,
} from "@/lib/recipeTypes";
import { isGroupCondition, isPredicateCondition } from "@/lib/recipeRuleAst";

export type SentenceComparator =
  | "ABOVE"
  | "BELOW"
  | "RISING_FASTER_THAN"
  | "FALLING_FASTER_THAN";

export type RuleSentenceForm = {
  sensorTagCode: string;
  comparator: SentenceComparator;
  threshold: number;
  dwellSeconds: number;
  targetTagCode: string;
  targetValue: number;
  executionMode: Extract<RuleExecutionMode, "SHADOW" | "PROPOSE_COMMAND">;
  cooldownSeconds: number;
  maxDeltaPerCommand: number | null;
  maxAutoCommandsPerHour: number | null;
  maxAutoCommandsPerBatch: number | null;
  optionalD2?: {
    comparator: "ABOVE" | "BELOW";
    thresholdPerSecond2: number;
  };
};

export const SENTENCE_ADVANCED_DEFAULTS = {
  cooldownSeconds: 60,
  maxDeltaPerCommand: null as number | null,
  maxAutoCommandsPerHour: null as number | null,
  maxAutoCommandsPerBatch: null as number | null,
};

function primaryPredicate(
  condition: RuleCondition,
): Extract<RuleCondition, { type: "PREDICATE" }> | null {
  if (isPredicateCondition(condition)) return condition;
  if (!isGroupCondition(condition) || condition.type !== "ALL") return null;
  const preds = condition.conditions.filter(isPredicateCondition);
  return preds[0] ?? null;
}

function optionalD2Predicate(
  condition: RuleCondition,
): Extract<RuleCondition, { type: "PREDICATE" }> | null {
  if (!isGroupCondition(condition) || condition.type !== "ALL") return null;
  const d2 = condition.conditions.filter(
    (c): c is Extract<RuleCondition, { type: "PREDICATE" }> =>
      isPredicateCondition(c) && c.metric === "D2",
  );
  return d2[0] ?? null;
}

export function canRoundTripToSentence(input: {
  executionMode: RuleExecutionMode;
  condition: RuleCondition;
  action: RuleAction;
}): boolean {
  if (input.executionMode === "ALERT" || input.executionMode === "AUTO_COMMAND") {
    return false;
  }
  const primary = primaryPredicate(input.condition);
  if (!primary) return false;
  if (primary.metric !== "VALUE" && primary.metric !== "D1") return false;
  if (!primary.tagCode?.trim()) return false;
  const op = primary.operator;
  if (op === "BETWEEN" || op === "OUTSIDE" || op === "GTE" || op === "LTE") return false;
  if (!input.action.targetTagCode?.trim()) return false;
  if (input.action.calculationMode !== "ABSOLUTE" || input.action.value == null) return false;
  if (isGroupCondition(input.condition)) {
    const extra = input.condition.conditions.filter(
      (c) => !(isPredicateCondition(c) && c === primary),
    );
    for (const child of extra) {
      if (!isPredicateCondition(child) || child.metric !== "D2") return false;
      if (child.operator !== "GT" && child.operator !== "LT") return false;
    }
  }
  return true;
}

export function sentenceFromRule(input: {
  executionMode: RuleExecutionMode;
  condition: RuleCondition;
  action: RuleAction;
  dwellSeconds: number;
  cooldownSeconds: number;
  maxDeltaPerCommand: number | null;
  maxAutoCommandsPerHour: number | null;
  maxAutoCommandsPerBatch: number | null;
}): RuleSentenceForm | null {
  if (!canRoundTripToSentence(input)) return null;
  const primary = primaryPredicate(input.condition)!;
  const comparator = comparatorFromPredicate(primary);
  if (!comparator) return null;
  const d2 = optionalD2Predicate(input.condition);
  return {
    sensorTagCode: primary.tagCode ?? "",
    comparator,
    threshold: displayThreshold(primary, comparator),
    dwellSeconds: input.dwellSeconds,
    targetTagCode: input.action.targetTagCode!,
    targetValue: input.action.value!,
    executionMode: input.executionMode as "SHADOW" | "PROPOSE_COMMAND",
    cooldownSeconds: input.cooldownSeconds,
    maxDeltaPerCommand: input.maxDeltaPerCommand,
    maxAutoCommandsPerHour: input.maxAutoCommandsPerHour,
    maxAutoCommandsPerBatch: input.maxAutoCommandsPerBatch,
    optionalD2: d2
      ? {
          comparator: d2.operator === "GT" ? "ABOVE" : "BELOW",
          thresholdPerSecond2: d2.threshold ?? 0,
        }
      : undefined,
  };
}

function comparatorFromPredicate(
  node: Extract<RuleCondition, { type: "PREDICATE" }>,
): SentenceComparator | null {
  if (node.metric === "VALUE") {
    if (node.operator === "GT") return "ABOVE";
    if (node.operator === "LT") return "BELOW";
    return null;
  }
  if (node.metric === "D1") {
    if (node.operator === "GT" && (node.threshold ?? 0) > 0) return "RISING_FASTER_THAN";
    if (node.operator === "LT" && (node.threshold ?? 0) < 0) return "FALLING_FASTER_THAN";
    return null;
  }
  return null;
}

function displayThreshold(
  node: Extract<RuleCondition, { type: "PREDICATE" }>,
  comparator: SentenceComparator,
): number {
  if (comparator === "RISING_FASTER_THAN" || comparator === "FALLING_FASTER_THAN") {
    return Math.abs((node.threshold ?? 0) * 60);
  }
  return node.threshold ?? 0;
}

export function buildConditionFromSentence(form: RuleSentenceForm): RuleCondition {
  const conditions: RuleCondition[] = [predicateFromSentence(form)];
  if (form.optionalD2) {
    const op: ComparisonOperator = form.optionalD2.comparator === "ABOVE" ? "GT" : "LT";
    conditions.push({
      type: "PREDICATE",
      metric: "D2",
      tagCode: form.sensorTagCode,
      operator: op,
      threshold: form.optionalD2.thresholdPerSecond2,
      low: null,
      high: null,
      minR2: null,
    });
  }
  if (conditions.length === 1) return conditions[0]!;
  return { type: "ALL", conditions };
}

function predicateFromSentence(
  form: RuleSentenceForm,
): Extract<RuleCondition, { type: "PREDICATE" }> {
  if (form.comparator === "ABOVE") {
    return {
      type: "PREDICATE",
      metric: "VALUE",
      tagCode: form.sensorTagCode,
      operator: "GT",
      threshold: form.threshold,
      low: null,
      high: null,
      minR2: null,
    };
  }
  if (form.comparator === "BELOW") {
    return {
      type: "PREDICATE",
      metric: "VALUE",
      tagCode: form.sensorTagCode,
      operator: "LT",
      threshold: form.threshold,
      low: null,
      high: null,
      minR2: null,
    };
  }
  const perSec = form.threshold / 60;
  if (form.comparator === "RISING_FASTER_THAN") {
    return {
      type: "PREDICATE",
      metric: "D1",
      tagCode: form.sensorTagCode,
      operator: "GT",
      threshold: perSec,
      low: null,
      high: null,
      minR2: null,
    };
  }
  return {
    type: "PREDICATE",
    metric: "D1",
    tagCode: form.sensorTagCode,
    operator: "LT",
    threshold: -perSec,
    low: null,
    high: null,
    minR2: null,
  };
}

export function buildActionFromSentence(form: RuleSentenceForm): RuleAction {
  return {
    targetTagCode: form.targetTagCode,
    calculationMode: "ABSOLUTE",
    value: form.targetValue,
    proposalTtlSeconds: 300,
    reasonTemplate: "Auto rule {ruleKey} proposes {proposedValue} on {targetTagCode}",
    alertSeverity: null,
    alertMessage: null,
  };
}