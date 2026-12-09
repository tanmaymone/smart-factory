"use client";

import { useState } from "react";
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
import { promoteRecipeRule, type RecipeApiError } from "@/lib/recipeApi";
import {
  promoteDialogCanSubmit,
  promoteRequestProofFlags,
} from "@/lib/recipePromoteFlow";
import type { RecipeRuleResponse } from "@/lib/recipeTypes";

export function RecipeRulePromoteDialog({
  open,
  versionId,
  rule,
  backtestBatchRunId,
  onOpenChange,
  onPromoted,
}: {
  open: boolean;
  versionId: string;
  rule: RecipeRuleResponse | null;
  backtestBatchRunId: string | null;
  onOpenChange: (open: boolean) => void;
  onPromoted: () => void;
}) {
  const [maxDelta, setMaxDelta] = useState(5);
  const [maxHour, setMaxHour] = useState(10);
  const [maxBatch, setMaxBatch] = useState(10);
  const [cooldown, setCooldown] = useState(60);
  const [error, setError] = useState<RecipeApiError | null>(null);
  const [busy, setBusy] = useState(false);

  if (!rule) return null;

  const canPromote = promoteDialogCanSubmit(backtestBatchRunId, rule.priorApprovedWriteAvailable);
  const proof = promoteRequestProofFlags(backtestBatchRunId, rule.priorApprovedWriteAvailable);

  return (
    <Dialog open={open} onOpenChange={onOpenChange}>
      <DialogContent data-testid="promote-rule-dialog">
        <DialogHeader>
          <DialogTitle>Promote to Auto-Control</DialogTitle>
        </DialogHeader>
        <div className="grid gap-2 sm:grid-cols-2">
          <NumField label="Max change per write" value={maxDelta} onChange={setMaxDelta} />
          <NumField label="Max auto-writes / hour" value={maxHour} onChange={setMaxHour} />
          <NumField label="Max auto-writes / batch" value={maxBatch} onChange={setMaxBatch} />
          <NumField label="Cooldown (s)" value={cooldown} onChange={setCooldown} />
        </div>
        {!canPromote ? (
          <p className="text-sm text-amber-400">
            Run Test on Past Data or wait for a prior approved write on this rule body.
          </p>
        ) : null}
        {error ? (
          <p className="text-sm text-rose-400">
            {error.code}: {error.message}
          </p>
        ) : null}
        <DialogFooter>
          <Button
            type="button"
            disabled={!canPromote || busy}
            data-testid="confirm-promote"
            onClick={() => {
              setBusy(true);
              void promoteRecipeRule(versionId, rule.id, {
                backtestBatchRunId: proof.backtestBatchRunId,
                usePriorApprovedWrites: proof.usePriorApprovedWrites,
                maxDeltaPerCommand: maxDelta,
                maxAutoCommandsPerHour: maxHour,
                maxAutoCommandsPerBatch: maxBatch,
                cooldownSeconds: cooldown,
              })
                .then(() => {
                  onPromoted();
                  onOpenChange(false);
                })
                .catch((e) => setError(e as RecipeApiError))
                .finally(() => setBusy(false));
            }}
          >
            Promote
          </Button>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  );
}

function NumField({
  label,
  value,
  onChange,
}: {
  label: string;
  value: number;
  onChange: (v: number) => void;
}) {
  return (
    <div className="space-y-1">
      <Label>{label}</Label>
      <Input type="number" value={value} onChange={(e) => onChange(Number(e.target.value))} />
    </div>
  );
}