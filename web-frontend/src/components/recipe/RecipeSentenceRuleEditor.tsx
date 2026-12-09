"use client";

import type React from "react";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import {
  Select,
  SelectContent,
  SelectItem,
  SelectTrigger,
  SelectValue,
} from "@/components/ui/select";
import { executionModeLabel } from "@/lib/recipePlainLanguage";
import type { RuleSentenceForm, SentenceComparator } from "@/lib/ruleSentenceBuilder";
import type { RuleExecutionMode } from "@/lib/recipeTypes";

const COMPARATORS: SentenceComparator[] = [
  "ABOVE",
  "BELOW",
  "RISING_FASTER_THAN",
  "FALLING_FASTER_THAN",
];

const SENTENCE_MODES: RuleExecutionMode[] = ["SHADOW", "PROPOSE_COMMAND"];

export function RecipeSentenceRuleEditor({
  form,
  readOnly,
  targetOptions,
  tagOptions,
  onChange,
}: {
  form: RuleSentenceForm;
  readOnly: boolean;
  targetOptions: string[];
  tagOptions: string[];
  onChange: (next: RuleSentenceForm) => void;
}) {
  return (
    <div className="rounded border border-border p-3 text-sm" data-testid="rule-sentence-editor">
      <p className="text-compact text-muted-foreground">When the rule reads:</p>
      <div className="mt-2 flex flex-wrap items-end gap-2">
        <Field label="Sensor tag">
          <Select
            disabled={readOnly}
            value={form.sensorTagCode || ""}
            onValueChange={(v) => onChange({ ...form, sensorTagCode: v })}
          >
            <SelectTrigger className="w-[180px]">
              <SelectValue placeholder="tag" />
            </SelectTrigger>
            <SelectContent>
              {tagOptions.map((code) => (
                <SelectItem key={code} value={code}>
                  {code}
                </SelectItem>
              ))}
            </SelectContent>
          </Select>
        </Field>
        <Field label="Condition">
          <Select
            disabled={readOnly}
            value={form.comparator}
            onValueChange={(v) => onChange({ ...form, comparator: v as SentenceComparator })}
          >
            <SelectTrigger className="w-[200px]">
              <SelectValue />
            </SelectTrigger>
            <SelectContent>
              {COMPARATORS.map((c) => (
                <SelectItem key={c} value={c}>
                  {comparatorLabel(c)}
                </SelectItem>
              ))}
            </SelectContent>
          </Select>
        </Field>
        <Field label="Value">
          <Input
            disabled={readOnly}
            className="w-24 font-mono"
            type="number"
            value={form.threshold}
            onChange={(e) =>
              onChange({ ...form, threshold: e.target.value === "" ? 0 : Number(e.target.value) })
            }
          />
        </Field>
        <Field label="Dwell (s)">
          <Input
            disabled={readOnly}
            className="w-20 font-mono"
            type="number"
            value={form.dwellSeconds}
            onChange={(e) =>
              onChange({
                ...form,
                dwellSeconds: e.target.value === "" ? 0 : Number(e.target.value),
              })
            }
          />
        </Field>
      </div>
      <div className="mt-3 flex flex-wrap items-end gap-2">
        <span className="text-compact text-muted-foreground">then set</span>
        <Field label="Writable tag">
          <Select
            disabled={readOnly}
            value={form.targetTagCode}
            onValueChange={(v) => onChange({ ...form, targetTagCode: v })}
          >
            <SelectTrigger className="w-[180px]">
              <SelectValue />
            </SelectTrigger>
            <SelectContent>
              {targetOptions.map((code) => (
                <SelectItem key={code} value={code}>
                  {code}
                </SelectItem>
              ))}
            </SelectContent>
          </Select>
        </Field>
        <Field label="To value">
          <Input
            disabled={readOnly}
            className="w-24 font-mono"
            type="number"
            value={form.targetValue}
            onChange={(e) =>
              onChange({
                ...form,
                targetValue: e.target.value === "" ? 0 : Number(e.target.value),
              })
            }
          />
        </Field>
        <Field label="Action">
          <Select
            disabled={readOnly}
            value={form.executionMode}
            onValueChange={(v) =>
              onChange({ ...form, executionMode: v as "SHADOW" | "PROPOSE_COMMAND" })
            }
          >
            <SelectTrigger className="w-[200px]">
              <SelectValue />
            </SelectTrigger>
            <SelectContent>
              {SENTENCE_MODES.map((m) => (
                <SelectItem key={m} value={m}>
                  {executionModeLabel(m)}
                </SelectItem>
              ))}
            </SelectContent>
          </Select>
        </Field>
      </div>
    </div>
  );
}

function Field({ label, children }: { label: string; children: React.ReactNode }) {
  return (
    <div className="space-y-1">
      <Label className="text-compact">{label}</Label>
      {children}
    </div>
  );
}

function comparatorLabel(c: SentenceComparator): string {
  switch (c) {
    case "ABOVE":
      return "above";
    case "BELOW":
      return "below";
    case "RISING_FASTER_THAN":
      return "rising faster than (per min)";
    case "FALLING_FASTER_THAN":
      return "falling faster than (per min)";
  }
}