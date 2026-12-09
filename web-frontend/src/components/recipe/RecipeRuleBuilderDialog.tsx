"use client";

import type React from "react";
import { useEffect, useMemo, useState } from "react";
import { Button } from "@/components/ui/button";
import {
  Dialog,
  DialogContent,
  DialogFooter,
  DialogHeader,
  DialogTitle,
} from "@/components/ui/dialog";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import {
  Select,
  SelectContent,
  SelectItem,
  SelectTrigger,
  SelectValue,
} from "@/components/ui/select";
import { RecipePredicateEditor } from "@/components/recipe/RecipePredicateEditor";
import { RecipeSentenceRuleEditor } from "@/components/recipe/RecipeSentenceRuleEditor";
import { executionModeLabel } from "@/lib/recipePlainLanguage";
import {
  validateAutoCommandLimits,
  validateDwellCooldown,
  validateRuleAction,
  validateRuleCondition,
  createPredicateCondition,
} from "@/lib/recipeRuleAst";
import {
  buildActionFromSentence,
  buildConditionFromSentence,
  canRoundTripToSentence,
  sentenceFromRule,
  SENTENCE_ADVANCED_DEFAULTS,
  type RuleSentenceForm,
} from "@/lib/ruleSentenceBuilder";
import type {
  RecipeFieldErrorDetail,
  RecipePhaseResponse,
  RecipeRuleRequest,
  RecipeRuleResponse,
  RuleExecutionMode,
  SignalCompatibilityWarningDto,
  TargetCalculationMode,
} from "@/lib/recipeTypes";
import type { TagMapping } from "@/lib/types";
import { isRegistryLive } from "@/lib/registryLiveness";

const SENTENCE_MODES: RuleExecutionMode[] = ["SHADOW", "PROPOSE_COMMAND"];
const CALC_MODES: TargetCalculationMode[] = [
  "ABSOLUTE",
  "DELTA_FROM_LIVE",
  "OFFSET_FROM_SETPOINT",
];

export function RecipeRuleBuilderDialog({
  open,
  rule,
  phases,
  tags,
  warnings,
  actorId,
  readOnly,
  onOpenChange,
  onSave,
}: {
  open: boolean;
  rule: RecipeRuleResponse | null;
  phases: RecipePhaseResponse[];
  tags: TagMapping[];
  warnings: SignalCompatibilityWarningDto[];
  actorId: string;
  readOnly: boolean;
  onOpenChange: (open: boolean) => void;
  onSave: (body: RecipeRuleRequest) => void;
}) {
  const [draft, setDraft] = useState<RecipeRuleRequest>(() => rule ?? defaultRule(actorId));
  useEffect(() => {
    if (open) {
      setDraft(rule ?? defaultRule(actorId));
    }
  }, [open, rule, actorId]);

  const errors = useMemo(() => {
    const list: RecipeFieldErrorDetail[] = [
      ...validateRuleCondition(draft.condition),
      ...validateRuleAction(draft.executionMode, draft.action),
      ...validateDwellCooldown(draft.dwellSeconds, draft.cooldownSeconds),
      ...validateAutoCommandLimits(
        draft.executionMode,
        draft.maxDeltaPerCommand,
        draft.maxAutoCommandsPerHour,
        draft.maxAutoCommandsPerBatch,
      ),
    ];
    return list;
  }, [draft]);

  const phase = phases.find((p) => p.id === draft.phaseId);
  const targetOptions =
    phase && phase.allowedManipulatedTags.length > 0
      ? phase.allowedManipulatedTags
      : tags
          .filter(
            (t) =>
              t.writable &&
              isRegistryLive({
                siteLifecycle: "ACTIVE",
                lineLifecycle: "ACTIVE",
                tagLifecycle: t.lifecycle,
              }),
          )
          .map((t) => t.tagCode);

  return (
    <Dialog open={open} onOpenChange={onOpenChange}>
      <DialogContent className="max-h-[90vh] overflow-y-auto" data-testid="rule-builder">
        <DialogHeader>
          <DialogTitle>{rule ? "Edit rule" : "Add rule"}</DialogTitle>
        </DialogHeader>
        <RuleFields
          draft={draft}
          setDraft={setDraft}
          readOnly={readOnly}
          phases={phases}
          tags={tags}
          warnings={warnings}
          targetOptions={targetOptions}
        />
        {!readOnly && errors.length ? (
          <ul className="text-sm text-rose-400" data-testid="rule-validation-errors">
            {errors.map((e) => (
              <li key={`${e.field}-${e.message}`}>
                {e.field}: {e.message}
              </li>
            ))}
          </ul>
        ) : null}
        {!readOnly ? (
          <DialogFooter>
            <Button type="button" disabled={errors.length > 0} onClick={() => onSave(draft)}>
              Save rule
            </Button>
          </DialogFooter>
        ) : null}
      </DialogContent>
    </Dialog>
  );
}

function defaultRule(actorId: string): RecipeRuleRequest {
  return {
    phaseId: null,
    ruleKey: "",
    name: "",
    priority: 100,
    executionMode: "SHADOW",
    condition: createPredicateCondition(),
    cooldownSeconds: SENTENCE_ADVANCED_DEFAULTS.cooldownSeconds,
    action: {
      targetTagCode: null,
      calculationMode: null,
      value: null,
      proposalTtlSeconds: 120,
      reasonTemplate: null,
      alertSeverity: null,
      alertMessage: null,
    },
    dwellSeconds: 0,
    maxDeltaPerCommand: null,
    maxAutoCommandsPerHour: null,
    maxAutoCommandsPerBatch: null,
    ownerActorId: actorId,
    enabled: true,
  };
}

function RuleFields({
  draft,
  setDraft,
  readOnly,
  phases,
  tags,
  warnings,
  targetOptions,
}: {
  draft: RecipeRuleRequest;
  setDraft: React.Dispatch<React.SetStateAction<RecipeRuleRequest>>;
  readOnly: boolean;
  phases: RecipePhaseResponse[];
  tags: TagMapping[];
  warnings: SignalCompatibilityWarningDto[];
  targetOptions: string[];
}) {
  const sentenceCapable = canRoundTripToSentence({
    executionMode: draft.executionMode,
    condition: draft.condition,
    action: draft.action,
  });
  const sentenceForm =
    sentenceFromRule(draft) ??
    ({
      sensorTagCode: "",
      comparator: "ABOVE",
      threshold: 0,
      dwellSeconds: draft.dwellSeconds,
      targetTagCode: draft.action.targetTagCode ?? "",
      targetValue: draft.action.value ?? 0,
      executionMode:
        draft.executionMode === "PROPOSE_COMMAND" ? "PROPOSE_COMMAND" : "SHADOW",
      cooldownSeconds: draft.cooldownSeconds || SENTENCE_ADVANCED_DEFAULTS.cooldownSeconds,
      maxDeltaPerCommand: draft.maxDeltaPerCommand,
      maxAutoCommandsPerHour: draft.maxAutoCommandsPerHour,
      maxAutoCommandsPerBatch: draft.maxAutoCommandsPerBatch,
    } satisfies RuleSentenceForm);

  const applySentence = (form: RuleSentenceForm) => {
    setDraft((d) => ({
      ...d,
      executionMode: form.executionMode,
      dwellSeconds: form.dwellSeconds,
      cooldownSeconds: form.cooldownSeconds,
      maxDeltaPerCommand: form.maxDeltaPerCommand,
      maxAutoCommandsPerHour: form.maxAutoCommandsPerHour,
      maxAutoCommandsPerBatch: form.maxAutoCommandsPerBatch,
      condition: buildConditionFromSentence(form),
      action: buildActionFromSentence(form),
    }));
  };

  const modeOptions =
    draft.executionMode === "AUTO_COMMAND" || draft.executionMode === "ALERT"
      ? (["SHADOW", "ALERT", "PROPOSE_COMMAND", "AUTO_COMMAND"] as RuleExecutionMode[])
      : SENTENCE_MODES;

  const tagOptions = tags.map((t) => t.tagCode);

  return (
    <div className="grid gap-2">
      <div className="grid gap-2 sm:grid-cols-2">
        <RuleInput
          label="Rule key"
          value={draft.ruleKey}
          readOnly={readOnly}
          onChange={(v) => setDraft((d) => ({ ...d, ruleKey: v }))}
        />
        <RuleInput
          label="Name"
          value={draft.name}
          readOnly={readOnly}
          onChange={(v) => setDraft((d) => ({ ...d, name: v }))}
        />
        <div className="space-y-1">
          <Label>Mode</Label>
          <Select
            disabled={readOnly}
            value={draft.executionMode}
            onValueChange={(v) =>
              setDraft((d) => ({ ...d, executionMode: v as RuleExecutionMode }))
            }
          >
            <SelectTrigger>
              <SelectValue />
            </SelectTrigger>
            <SelectContent>
              {modeOptions.map((m) => (
                <SelectItem key={m} value={m}>
                  {executionModeLabel(m)}
                </SelectItem>
              ))}
            </SelectContent>
          </Select>
        </div>
        <div className="space-y-1">
          <Label>Phase</Label>
          <Select
            disabled={readOnly}
            value={draft.phaseId ?? "none"}
            onValueChange={(v) =>
              setDraft((d) => ({ ...d, phaseId: v === "none" ? null : v }))
            }
          >
            <SelectTrigger>
              <SelectValue />
            </SelectTrigger>
            <SelectContent>
              <SelectItem value="none">All phases</SelectItem>
              {phases.map((p) => (
                <SelectItem key={p.id} value={p.id}>
                  {p.phaseCode}
                </SelectItem>
              ))}
            </SelectContent>
          </Select>
        </div>
      </div>
      {sentenceCapable ? (
        <RecipeSentenceRuleEditor
          form={sentenceForm}
          readOnly={readOnly}
          targetOptions={targetOptions}
          tagOptions={tagOptions}
          onChange={applySentence}
        />
      ) : null}
      <details className="rounded border border-border p-2" open={!sentenceCapable}>
        <summary className="cursor-pointer text-compact text-muted-foreground">Advanced</summary>
        <div className="mt-2 grid gap-2 sm:grid-cols-2">
          <RuleInput
            label="Must stay true for (s)"
            value={String(draft.dwellSeconds)}
            readOnly={readOnly}
            onChange={(v) =>
              setDraft((d) => ({ ...d, dwellSeconds: v === "" ? 0 : Number(v) }))
            }
          />
          <RuleInput
            label="Wait before repeating (s)"
            value={String(draft.cooldownSeconds)}
            readOnly={readOnly}
            onChange={(v) =>
              setDraft((d) => ({ ...d, cooldownSeconds: v === "" ? 0 : Number(v) }))
            }
          />
        </div>
        <RecipePredicateEditor
          condition={draft.condition}
          tags={tags}
          warnings={warnings}
          readOnly={readOnly}
          onChange={(condition) => setDraft((d) => ({ ...d, condition }))}
        />
      </details>
      {(draft.executionMode === "PROPOSE_COMMAND" || draft.executionMode === "AUTO_COMMAND") && (
        <div className="grid gap-2 sm:grid-cols-2">
          <div className="space-y-1">
            <Label>Target tag</Label>
            <Select
              disabled={readOnly}
              value={draft.action.targetTagCode ?? ""}
              onValueChange={(v) =>
                setDraft((d) => ({ ...d, action: { ...d.action, targetTagCode: v } }))
              }
            >
              <SelectTrigger>
                <SelectValue placeholder="MV" />
              </SelectTrigger>
              <SelectContent>
                {targetOptions.map((code) => (
                  <SelectItem key={code} value={code}>
                    {code}
                  </SelectItem>
                ))}
              </SelectContent>
            </Select>
          </div>
          <div className="space-y-1">
            <Label>Calculation mode</Label>
            <Select
              disabled={readOnly}
              value={draft.action.calculationMode ?? ""}
              onValueChange={(v) =>
                setDraft((d) => ({
                  ...d,
                  action: { ...d.action, calculationMode: v as TargetCalculationMode },
                }))
              }
            >
              <SelectTrigger>
                <SelectValue />
              </SelectTrigger>
              <SelectContent>
                {CALC_MODES.map((m) => (
                  <SelectItem key={m} value={m}>
                    {m}
                  </SelectItem>
                ))}
              </SelectContent>
            </Select>
          </div>
          <RuleInput
            label="Value"
            value={draft.action.value != null ? String(draft.action.value) : ""}
            readOnly={readOnly}
            onChange={(v) =>
              setDraft((d) => ({
                ...d,
                action: { ...d.action, value: Number(v) },
              }))
            }
          />
          <RuleInput
            label="Reason template"
            value={draft.action.reasonTemplate ?? ""}
            readOnly={readOnly}
            onChange={(v) =>
              setDraft((d) => ({ ...d, action: { ...d.action, reasonTemplate: v } }))
            }
          />
        </div>
      )}
      {draft.executionMode === "AUTO_COMMAND" && (
        <div className="grid gap-2 sm:grid-cols-3">
          <RuleInput
            label="Max delta / command"
            value={draft.maxDeltaPerCommand != null ? String(draft.maxDeltaPerCommand) : ""}
            readOnly={readOnly}
            onChange={(v) =>
              setDraft((d) => ({ ...d, maxDeltaPerCommand: Number(v) || null }))
            }
          />
          <RuleInput
            label="Max auto / hour"
            value={
              draft.maxAutoCommandsPerHour != null ? String(draft.maxAutoCommandsPerHour) : ""
            }
            readOnly={readOnly}
            onChange={(v) =>
              setDraft((d) => ({ ...d, maxAutoCommandsPerHour: Number(v) || null }))
            }
          />
          <RuleInput
            label="Max auto / batch"
            value={
              draft.maxAutoCommandsPerBatch != null ? String(draft.maxAutoCommandsPerBatch) : ""
            }
            readOnly={readOnly}
            onChange={(v) =>
              setDraft((d) => ({ ...d, maxAutoCommandsPerBatch: Number(v) || null }))
            }
          />
        </div>
      )}
      {draft.executionMode === "ALERT" && (
        <RuleInput
          label="Alert message"
          value={draft.action.alertMessage ?? ""}
          readOnly={readOnly}
          onChange={(v) =>
            setDraft((d) => ({ ...d, action: { ...d.action, alertMessage: v } }))
          }
        />
      )}
    </div>
  );
}

function RuleInput({
  label,
  value,
  readOnly,
  onChange,
}: {
  label: string;
  value: string;
  readOnly: boolean;
  onChange: (v: string) => void;
}) {
  return (
    <div className="space-y-1">
      <Label>{label}</Label>
      <Input value={value} disabled={readOnly} onChange={(e) => onChange(e.target.value)} />
    </div>
  );
}