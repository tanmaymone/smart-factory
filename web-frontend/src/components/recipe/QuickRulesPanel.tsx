"use client";

import { useEffect, useState } from "react";
import { Button } from "@/components/ui/button";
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
import { createQuickRule, type RecipeApiError } from "@/lib/recipeApi";
import type { QuickRuleResponse, RuleExecutionMode } from "@/lib/recipeTypes";
import type { SentenceComparator } from "@/lib/ruleSentenceBuilder";

export function QuickRulesPanel({
  siteId,
  lineId,
  writableTags,
  sensorTags,
  onCreated,
}: {
  siteId: string;
  lineId: string;
  writableTags: string[];
  sensorTags: string[];
  onCreated: (created: QuickRuleResponse) => void | Promise<void>;
}) {
  const [sensorTagCode, setSensor] = useState(sensorTags[0] ?? "");
  const [targetTagCode, setTarget] = useState(writableTags[0] ?? "");
  const [comparator, setComparator] = useState<SentenceComparator>("ABOVE");
  const [threshold, setThreshold] = useState(80);
  const [dwellSeconds, setDwell] = useState(0);
  const [targetValue, setTargetValue] = useState(45);
  const [startingMode, setStartingMode] = useState<RuleExecutionMode>("PROPOSE_COMMAND");
  const [error, setError] = useState<RecipeApiError | null>(null);
  const [success, setSuccess] = useState<QuickRuleResponse | null>(null);
  const [busy, setBusy] = useState(false);

  useEffect(() => {
    if (sensorTags.length === 0) {
      setSensor("");
      return;
    }
    if (!sensorTags.includes(sensorTagCode)) {
      setSensor(sensorTags[0]);
    }
  }, [sensorTags, sensorTagCode]);

  useEffect(() => {
    if (writableTags.length === 0) {
      setTarget("");
      return;
    }
    if (!writableTags.includes(targetTagCode)) {
      setTarget(writableTags[0]);
    }
  }, [writableTags, targetTagCode]);

  return (
    <section className="rounded-lg border border-border bg-card p-4" data-testid="quick-rules-panel">
      <h3 className="text-sm font-medium">Quick Rule</h3>
      <p className="mt-1 text-sm text-muted-foreground">
        Adds a rule to the hidden Quick Rules recipe. Applies on the next batch started with Quick Rules.
      </p>
      <div className="mt-3 grid gap-2 sm:grid-cols-2">
        <LabeledSelect
          label="Sensor tag"
          value={sensorTagCode}
          options={sensorTags}
          onChange={setSensor}
        />
        <LabeledSelect
          label="Writable tag"
          value={targetTagCode}
          options={writableTags}
          onChange={setTarget}
        />
        <LabeledSelect
          label="Condition"
          value={comparator}
          options={["ABOVE", "BELOW", "RISING_FASTER_THAN", "FALLING_FASTER_THAN"]}
          onChange={(v) => setComparator(v as SentenceComparator)}
        />
        <div className="space-y-1">
          <Label>Threshold</Label>
          <Input
            type="number"
            value={threshold}
            onChange={(e) => setThreshold(Number(e.target.value))}
          />
        </div>
        <div className="space-y-1">
          <Label>Dwell (s)</Label>
          <Input type="number" value={dwellSeconds} onChange={(e) => setDwell(Number(e.target.value))} />
        </div>
        <div className="space-y-1">
          <Label>Target value</Label>
          <Input
            type="number"
            value={targetValue}
            onChange={(e) => setTargetValue(Number(e.target.value))}
          />
        </div>
        <LabeledSelect
          label="Starting mode"
          value={startingMode}
          options={["SHADOW", "PROPOSE_COMMAND"]}
          labelFn={(v) => executionModeLabel(v as RuleExecutionMode)}
          onChange={(v) => setStartingMode(v as RuleExecutionMode)}
        />
      </div>
      <Button
        type="button"
        className="mt-3"
        disabled={busy || !sensorTagCode || !targetTagCode}
        onClick={() => {
          setBusy(true);
          setError(null);
          setSuccess(null);
          void createQuickRule({
            siteId,
            lineId,
            sensorTagCode,
            targetTagCode,
            targetValue,
            startingMode,
            condition: { comparator, threshold, dwellSeconds },
            safety: { cooldownSeconds: 60, accelerationComparator: null, accelerationPerSecond2: null },
          })
            .then(async (created) => {
              setSuccess(created);
              await onCreated(created);
            })
            .catch((e) => setError(e as RecipeApiError))
            .finally(() => setBusy(false));
        }}
      >
        {busy ? "Saving…" : "Save Quick Rule"}
      </Button>
      {success ? (
        <div className="mt-2 space-y-1 text-sm" data-testid="quick-rule-success">
          <p className="text-emerald-400">Rule saved ({success.ruleKey}).</p>
          <p className="text-muted-foreground">
            {success.versionStatus === "DRAFT"
              ? "Review the Quick Rules draft below. A different approver must approve it before you can start a batch with Quick Rules."
              : "Start a batch and choose Quick Rules to run this rule."}
          </p>
        </div>
      ) : null}
      {error ? (
        <p className="mt-2 text-sm text-rose-400" role="alert">
          {error.code}: {error.message}
        </p>
      ) : null}
    </section>
  );
}

function LabeledSelect({
  label,
  value,
  options,
  onChange,
  labelFn,
}: {
  label: string;
  value: string;
  options: string[];
  onChange: (v: string) => void;
  labelFn?: (v: string) => string;
}) {
  return (
    <div className="space-y-1">
      <Label>{label}</Label>
      <Select value={value} onValueChange={onChange} disabled={options.length === 0}>
        <SelectTrigger>
          <SelectValue placeholder={options.length === 0 ? "No tags" : undefined} />
        </SelectTrigger>
        <SelectContent>
          {options.map((o) => (
            <SelectItem key={o} value={o}>
              {labelFn ? labelFn(o) : o}
            </SelectItem>
          ))}
        </SelectContent>
      </Select>
    </div>
  );
}