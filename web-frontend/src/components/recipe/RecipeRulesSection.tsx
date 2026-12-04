"use client";

import { Button } from "@/components/ui/button";
import { summarizeRuleCondition } from "@/lib/recipeRuleAst";
import type { RecipeRuleResponse } from "@/lib/recipeTypes";

export function RecipeRulesSection({
  rules,
  readOnly,
  onAdd,
  onEdit,
}: {
  rules: RecipeRuleResponse[];
  readOnly: boolean;
  onAdd: () => void;
  onEdit: (rule: RecipeRuleResponse) => void;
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
                {rule.ruleKey} · {rule.executionMode}
              </p>
              <p className="text-muted-foreground">{summarizeRuleCondition(rule.condition)}</p>
            </div>
            <Button
              type="button"
              size="sm"
              variant="secondary"
              disabled={readOnly}
              onClick={() => onEdit(rule)}
            >
              {readOnly ? "View" : "Edit"}
            </Button>
          </li>
        ))}
      </ul>
    </section>
  );
}