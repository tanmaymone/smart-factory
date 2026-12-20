import { isGroupCondition, isPredicateCondition } from "@/lib/recipeRuleAst";
import type { RuleAction, RuleCondition } from "@/lib/recipeTypes";
import { cooldownLabel, dwellLabel, maxDeltaLabel } from "@/lib/recipePlainLanguage";

const OP_SYMBOL: Record<string, string> = {
  GT: ">",
  GTE: ">=",
  LT: "<",
  LTE: "<=",
};

function formatMetric(metric: string, tag: string): string {
  const t = tag.trim() || "…";
  return `${metric}(${t})`;
}

function formatPredicate(
  node: Extract<RuleCondition, { type: "PREDICATE" }>,
): string {
  const tag = node.tagCode?.trim() || "…";
  const head = formatMetric(node.metric, tag);
  if (node.operator === "BETWEEN") {
    const low = node.low ?? "…";
    const high = node.high ?? "…";
    return `${head} between ${low} and ${high}`;
  }
  if (node.operator === "OUTSIDE") {
    const low = node.low ?? "…";
    const high = node.high ?? "…";
    return `${head} outside ${low}..${high}`;
  }
  const sym = OP_SYMBOL[node.operator] ?? node.operator;
  const thr = node.threshold ?? "…";
  return `${head} ${sym} ${thr}`;
}

function formatConditionPhrase(condition: RuleCondition, depth: number): string {
  if (isPredicateCondition(condition)) {
    return formatPredicate(condition);
  }
  if (isGroupCondition(condition)) {
    const joiner = condition.type === "ALL" ? " AND " : " OR ";
    const parts = condition.conditions.map((c) => formatConditionPhrase(c, depth + 1));
    const inner = parts.join(joiner);
    return depth > 1 ? `(${inner})` : inner;
  }
  return "…";
}

function formatActionValue(action: RuleAction, targetIsInt: boolean): string {
  const v = action.targetValue;
  if (v == null || !Number.isFinite(v)) return "…";
  if (targetIsInt && Number.isInteger(v)) return String(Math.trunc(v));
  return String(v);
}

export function formatRuleConditionPhrase(
  condition: RuleCondition | null | undefined,
): string {
  if (condition == null) return "(incomplete condition)";
  return formatConditionPhrase(condition, 1);
}

export function formatRuleSummaryBanner(input: {
  condition: RuleCondition | null | undefined;
  action: RuleAction | null | undefined;
  targetTagDataType?: string | null;
}): string {
  const when = formatRuleConditionPhrase(input.condition);
  const tag = input.action?.targetTagCode?.trim() || "…";
  const isInt = input.targetTagDataType?.toUpperCase() === "INT";
  const val = input.action
    ? formatActionValue(input.action, isInt)
    : "…";
  return `WHEN ${when} → SET ${tag} = ${val}`;
}

export function formatRuleGuardrailsSubline(input: {
  dwellSeconds: number;
  cooldownSeconds: number;
  maxDeltaPerCommand: number | null | undefined;
}): string {
  const parts: string[] = [dwellLabel(input.dwellSeconds), cooldownLabel(input.cooldownSeconds)];
  if (input.maxDeltaPerCommand != null && input.maxDeltaPerCommand > 0) {
    parts.push(maxDeltaLabel(input.maxDeltaPerCommand));
  }
  return parts.join(" · ");
}