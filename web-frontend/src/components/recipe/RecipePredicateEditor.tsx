"use client";

import type React from "react";
import { useState } from "react";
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
import {
  createPredicateCondition,
  isGroupCondition,
  isPredicateCondition,
} from "@/lib/recipeRuleAst";
import type {
  ComparisonOperator,
  RuleCondition,
  SignalCompatibilityWarningDto,
  SignalMetric,
} from "@/lib/recipeTypes";
import type { TagMapping } from "@/lib/types";
import { isRegistryLive } from "@/lib/registryLiveness";

const METRICS: SignalMetric[] = [
  "VALUE",
  "D1",
  "D2",
  "PHASE_ELAPSED_SEC",
  "DELTA_FROM_SETPOINT",
];
const OPS: ComparisonOperator[] = ["GT", "GTE", "LT", "LTE", "BETWEEN", "OUTSIDE"];

export function RecipePredicateEditor({
  condition,
  onChange,
  tags,
  warnings,
  readOnly,
}: {
  condition: RuleCondition;
  onChange: (next: RuleCondition) => void;
  tags: TagMapping[];
  warnings: SignalCompatibilityWarningDto[];
  readOnly: boolean;
}) {
  const [jsonOpen, setJsonOpen] = useState(false);
  const liveTags = tags.filter((t) =>
    isRegistryLive({
      siteLifecycle: "ACTIVE",
      lineLifecycle: "ACTIVE",
      tagLifecycle: t.lifecycle,
    }),
  );

  return (
    <div className="space-y-2 rounded border border-border p-2">
      {isGroupCondition(condition) ? (
        <div className="space-y-2">
          <Label>Group {condition.type}</Label>
          {condition.conditions.map((child, index) => (
            <RecipePredicateEditor
              key={`${condition.type}-${index}`}
              condition={child}
              tags={tags}
              warnings={warnings}
              readOnly={readOnly}
              onChange={(next) => {
                const nextChildren = [...condition.conditions];
                nextChildren[index] = next;
                onChange({ type: condition.type, conditions: nextChildren });
              }}
            />
          ))}
          {!readOnly ? (
            <Button
              type="button"
              size="sm"
              variant="secondary"
              onClick={() =>
                onChange({
                  type: condition.type,
                  conditions: [...condition.conditions, createPredicateCondition()],
                })
              }
            >
              Add predicate
            </Button>
          ) : null}
        </div>
      ) : isPredicateCondition(condition) ? (
        <PredicateFields
          node={condition}
          readOnly={readOnly}
          liveTags={liveTags}
          warnings={warnings}
          onChange={onChange}
        />
      ) : null}
      <Button type="button" size="sm" variant="secondary" onClick={() => setJsonOpen((v) => !v)}>
        {jsonOpen ? "Hide" : "Show"} JSON preview
      </Button>
      {jsonOpen ? (
        <pre className="max-h-40 overflow-auto text-compact font-mono text-muted-foreground">
          {JSON.stringify(condition, null, 2)}
        </pre>
      ) : null}
    </div>
  );
}

function PredicateFields({
  node,
  readOnly,
  liveTags,
  warnings,
  onChange,
}: {
  node: Extract<RuleCondition, { type: "PREDICATE" }>;
  readOnly: boolean;
  liveTags: TagMapping[];
  warnings: SignalCompatibilityWarningDto[];
  onChange: (next: RuleCondition) => void;
}) {
  const warn = warnings.find((w) => w.tagCode === node.tagCode);
  const rangeOp = node.operator === "BETWEEN" || node.operator === "OUTSIDE";
  const patch = (partial: Partial<typeof node>) =>
    onChange({ ...node, ...partial });

  return (
    <div className="grid gap-2 sm:grid-cols-2" data-testid="predicate-editor">
      <div className="space-y-1">
        <Label>Metric</Label>
        <Select
          disabled={readOnly}
          value={node.metric}
          onValueChange={(v) => {
            const metric = v as SignalMetric;
            patch({
              metric,
              tagCode: metric === "PHASE_ELAPSED_SEC" ? null : node.tagCode ?? "",
              minR2: metric === "D1" || metric === "D2" ? node.minR2 : null,
            });
          }}
        >
          <SelectTrigger>
            <SelectValue />
          </SelectTrigger>
          <SelectContent>
            {METRICS.map((m) => (
              <SelectItem key={m} value={m}>
                {m}
              </SelectItem>
            ))}
          </SelectContent>
        </Select>
      </div>
      {node.metric !== "PHASE_ELAPSED_SEC" ? (
        <div className="space-y-1">
          <Label>Tag</Label>
          <Select
            disabled={readOnly}
            value={node.tagCode ?? ""}
            onValueChange={(v) => patch({ tagCode: v })}
          >
            <SelectTrigger>
              <SelectValue placeholder="Select tag" />
            </SelectTrigger>
            <SelectContent>
              {liveTags.map((t) => (
                <SelectItem key={t.id} value={t.tagCode}>
                  {t.tagCode}
                </SelectItem>
              ))}
            </SelectContent>
          </Select>
        </div>
      ) : null}
      <div className="space-y-1">
        <Label>Operator</Label>
        <Select
          disabled={readOnly}
          value={node.operator}
          onValueChange={(v) => patch({ operator: v as ComparisonOperator })}
        >
          <SelectTrigger>
            <SelectValue />
          </SelectTrigger>
          <SelectContent>
            {OPS.map((op) => (
              <SelectItem key={op} value={op}>
                {op}
              </SelectItem>
            ))}
          </SelectContent>
        </Select>
      </div>
      {rangeOp ? (
        <>
          <NumInput label="Low" value={node.low} readOnly={readOnly} onChange={(v) => patch({ low: v })} />
          <NumInput label="High" value={node.high} readOnly={readOnly} onChange={(v) => patch({ high: v })} />
        </>
      ) : (
        <NumInput
          label="Threshold"
          value={node.threshold}
          readOnly={readOnly}
          onChange={(v) => patch({ threshold: v })}
        />
      )}
      {node.metric === "D1" || node.metric === "D2" ? (
        <NumInput
          label="Min R²"
          value={node.minR2}
          readOnly={readOnly}
          onChange={(v) => patch({ minR2: v })}
        />
      ) : null}
      {warn ? (
        <p className="text-compact text-amber-300 sm:col-span-2">
          {warn.code} on {warn.tagCode}
        </p>
      ) : null}
    </div>
  );
}

function NumInput({
  label,
  value,
  readOnly,
  onChange,
}: {
  label: string;
  value: number | null;
  readOnly: boolean;
  onChange: (v: number | null) => void;
}) {
  return (
    <div className="space-y-1">
      <Label>{label}</Label>
      <Input
        type="number"
        disabled={readOnly}
        value={value ?? ""}
        onChange={(e) => {
          const raw = e.target.value;
          onChange(raw === "" ? null : Number(raw));
        }}
      />
    </div>
  );
}