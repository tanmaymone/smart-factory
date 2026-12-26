"use client";

import { RecipePredicateEditor } from "@/components/recipe/RecipePredicateEditor";
import { Input } from "@/components/ui/input";
import { LabelWithInfo } from "@/components/help/LabelWithInfo";
import {
  Select,
  SelectContent,
  SelectItem,
  SelectTrigger,
  SelectValue,
} from "@/components/ui/select";
import type {
  RuleAction,
  RuleCondition,
  SignalCompatibilityWarningDto,
} from "@/lib/recipeTypes";
import type { TagMapping } from "@/lib/types";

export function RecipeDraftEditor({
  condition,
  onConditionChange,
  action,
  onActionChange,
  dwellSeconds,
  onDwellChange,
  cooldownSeconds,
  onCooldownChange,
  numericTags,
  writableNumericTags,
  warnings,
}: {
  condition: RuleCondition;
  onConditionChange: (c: RuleCondition) => void;
  action: RuleAction;
  onActionChange: (a: RuleAction) => void;
  dwellSeconds: number;
  onDwellChange: (n: number) => void;
  cooldownSeconds: number;
  onCooldownChange: (n: number) => void;
  numericTags: TagMapping[];
  writableNumericTags: TagMapping[];
  warnings: SignalCompatibilityWarningDto[];
}) {
  return (
    <div className="space-y-4" data-testid="recipe-draft-editor">
      <section className="rounded-lg border border-border bg-card p-4 shadow-[inset_0_1px_0_0_rgba(255,255,255,0.06)]">
        <h3 className="mb-3 text-sm font-medium">Trigger condition</h3>
        <RecipePredicateEditor
          condition={condition}
          onChange={onConditionChange}
          tags={numericTags}
          warnings={warnings}
          readOnly={false}
          showJsonPreview={false}
        />
      </section>
      <div className="flex justify-center text-compact text-muted-foreground" aria-hidden>
        ↓ THEN
      </div>
      <section className="rounded-lg border border-border bg-card p-4 shadow-[inset_0_1px_0_0_rgba(255,255,255,0.06)]">
        <h3 className="mb-3 text-sm font-medium">Write action &amp; guardrails</h3>
        <div className="grid gap-3 sm:grid-cols-2">
          <div className="space-y-1 sm:col-span-2">
            <LabelWithInfo termId="recipes.target-tag" cue="muted">
              Target tag
            </LabelWithInfo>
            <Select
              value={action.targetTagCode || undefined}
              onValueChange={(v) => onActionChange({ ...action, targetTagCode: v })}
            >
              <SelectTrigger>
                <SelectValue placeholder="Writable numeric tag" />
              </SelectTrigger>
              <SelectContent>
                {writableNumericTags.map((t) => (
                  <SelectItem key={t.id} value={t.tagCode}>
                    {t.tagCode}
                  </SelectItem>
                ))}
              </SelectContent>
            </Select>
          </div>
          <div className="space-y-1">
            <LabelWithInfo termId="write.target-value" htmlFor="target-value" cue="muted">
              Target value
            </LabelWithInfo>
            <Input
              id="target-value"
              type="number"
              value={action.targetValue}
              onChange={(e) =>
                onActionChange({ ...action, targetValue: Number(e.target.value) })
              }
            />
          </div>
          <div className="space-y-1">
            <LabelWithInfo termId="recipes.max-delta" htmlFor="max-delta" cue="muted">
              Max delta / command
            </LabelWithInfo>
            <Input
              id="max-delta"
              type="number"
              value={action.maxDeltaPerCommand ?? ""}
              placeholder="Optional"
              onChange={(e) => {
                const raw = e.target.value.trim();
                onActionChange({
                  ...action,
                  maxDeltaPerCommand: raw === "" ? null : Number(raw),
                });
              }}
            />
          </div>
          <div className="space-y-1">
            <LabelWithInfo termId="recipes.dwell" htmlFor="dwell" cue="muted">
              Dwell (sec)
            </LabelWithInfo>
            <Input
              id="dwell"
              type="number"
              min={0}
              value={dwellSeconds}
              onChange={(e) => onDwellChange(Number(e.target.value))}
            />
          </div>
          <div className="space-y-1">
            <LabelWithInfo termId="recipes.cooldown" htmlFor="cooldown" cue="muted">
              Cooldown (sec)
            </LabelWithInfo>
            <Input
              id="cooldown"
              type="number"
              min={0}
              value={cooldownSeconds}
              onChange={(e) => onCooldownChange(Number(e.target.value))}
            />
          </div>
        </div>
      </section>
    </div>
  );
}