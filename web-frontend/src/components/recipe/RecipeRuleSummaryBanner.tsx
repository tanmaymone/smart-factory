"use client";

import { formatRuleGuardrailsSubline, formatRuleSummaryBanner } from "@/lib/recipeRuleSummary";
import type { RuleAction, RuleCondition } from "@/lib/recipeTypes";

export function RecipeRuleSummaryBanner({
  condition,
  action,
  dwellSeconds,
  cooldownSeconds,
  targetTagDataType,
  muted,
}: {
  condition: RuleCondition | null | undefined;
  action: RuleAction | null | undefined;
  dwellSeconds: number;
  cooldownSeconds: number;
  targetTagDataType?: string | null;
  muted?: boolean;
}) {
  const headline = formatRuleSummaryBanner({ condition, action, targetTagDataType });
  const sub = formatRuleGuardrailsSubline({
    dwellSeconds,
    cooldownSeconds,
    maxDeltaPerCommand: action?.maxDeltaPerCommand,
  });
  return (
    <div
      data-testid="recipe-rule-summary-banner"
      className={
        muted
          ? "rounded-md border border-dashed border-border bg-muted/20 px-3 py-2"
          : "rounded-md border border-border bg-card px-3 py-2 shadow-[inset_0_1px_0_0_rgba(255,255,255,0.06)]"
      }
    >
      <p className="font-display text-sm font-medium tracking-wide text-foreground">{headline}</p>
      <p className="mt-1 text-compact text-muted-foreground">{sub}</p>
    </div>
  );
}