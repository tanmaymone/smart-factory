"use client";

import { Button } from "@/components/ui/button";
import { executionModeLabel, promoteSafetySummaryLines } from "@/lib/recipePlainLanguage";
import { isPromoteButtonEnabled } from "@/lib/recipePromoteFlow";
import { summarizeRuleCondition } from "@/lib/recipeRuleAst";
import type { RecipeRuleResponse } from "@/lib/recipeTypes";

export function RecipeRulesSection({
  rules,
  readOnly,
  canPromote,
  backtestReadyRuleId,
  onAdd,
  onEdit,
  onPromote,
  onBacktest,
  onDelete,
  deletingRuleId,
}: {
  rules: RecipeRuleResponse[];
  readOnly: boolean;
  canPromote: boolean;
  backtestReadyRuleId: string | null;
  onAdd: () => void;
  onEdit: (rule: RecipeRuleResponse) => void;
  onPromote: (rule: RecipeRuleResponse) => void;
  onBacktest: (rule: RecipeRuleResponse) => void;
  onDelete?: (rule: RecipeRuleResponse) => void;
  deletingRuleId?: string | null;
}) {
  return (
    <section className="rounded-lg border border-border bg-card p-4">
      <div className="mb-2 flex items-center justify-between">
        <h3 className="text-sm font-medium">Rules</h3>
        {!readOnly ? (
          <Button type="button" size="sm" onClick={onAdd}>
            Add rule
          </Button>
        ) : null}
      </div>
      <ul className="space-y-2 text-sm">
        {rules.map((rule) => (
          <li
            key={rule.id}
            className="flex items-start justify-between gap-2 border-t border-border pt-2"
          >
            <div>
              <p className="font-mono text-compact">
                {rule.ruleKey} · {executionModeLabel(rule.executionMode)}
              </p>
              <p className="text-muted-foreground">{summarizeRuleCondition(rule.condition)}</p>
              {rule.executionMode === "AUTO_COMMAND" ? (
                <ul className="mt-1 text-compact text-muted-foreground">
                  {promoteSafetySummaryLines({
                    maxDeltaPerCommand: rule.maxDeltaPerCommand,
                    maxAutoCommandsPerHour: rule.maxAutoCommandsPerHour,
                    maxAutoCommandsPerBatch: rule.maxAutoCommandsPerBatch,
                    cooldownSeconds: rule.cooldownSeconds,
                  }).map((line) => (
                    <li key={line}>{line}</li>
                  ))}
                </ul>
              ) : null}
            </div>
            <div className="flex flex-col gap-1">
              <Button
                type="button"
                size="sm"
                variant="secondary"
                disabled={readOnly && rule.executionMode !== "AUTO_COMMAND"}
                onClick={() => onEdit(rule)}
              >
                {readOnly ? "View" : "Edit"}
              </Button>
              {!readOnly && onDelete ? (
                <Button
                  type="button"
                  size="sm"
                  variant="danger"
                  data-testid={`delete-${rule.ruleKey}`}
                  disabled={deletingRuleId === rule.id}
                  onClick={() => onDelete(rule)}
                >
                  {deletingRuleId === rule.id ? "Deleting…" : "Delete"}
                </Button>
              ) : null}
              {canPromote && rule.executionMode !== "AUTO_COMMAND" ? (
                <>
                  <Button type="button" size="sm" variant="secondary" onClick={() => onBacktest(rule)}>
                    Test on Past Data
                  </Button>
                  <Button
                    type="button"
                    size="sm"
                    data-testid={`promote-${rule.ruleKey}`}
                    disabled={!isPromoteButtonEnabled(rule, backtestReadyRuleId)}
                    onClick={() => onPromote(rule)}
                  >
                    Promote to Auto-Control
                  </Button>
                </>
              ) : null}
            </div>
          </li>
        ))}
      </ul>
    </section>
  );
}