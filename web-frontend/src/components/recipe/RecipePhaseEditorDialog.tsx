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
import type { RecipePhaseRequest, RecipePhaseResponse } from "@/lib/recipeTypes";

export function RecipePhaseEditorDialog({
  open,
  phase,
  readOnly,
  onOpenChange,
  onSave,
}: {
  open: boolean;
  phase: RecipePhaseResponse | null;
  readOnly: boolean;
  onOpenChange: (open: boolean) => void;
  onSave: (body: RecipePhaseRequest) => void;
}) {
  const [draft, setDraft] = useState<RecipePhaseRequest>(
    phase ?? emptyPhase(),
  );

  return (
    <Dialog open={open} onOpenChange={onOpenChange}>
      <DialogContent data-testid="phase-editor">
        <DialogHeader>
          <DialogTitle>{phase ? "Edit phase" : "Add phase"}</DialogTitle>
        </DialogHeader>
        <PhaseFields draft={draft} setDraft={setDraft} readOnly={readOnly} />
        {!readOnly ? (
          <DialogFooter>
            <Button type="button" onClick={() => onSave(draft)}>
              Save phase
            </Button>
          </DialogFooter>
        ) : null}
      </DialogContent>
    </Dialog>
  );
}

function emptyPhase(): RecipePhaseRequest {
  return {
    sequenceOrder: 1,
    phaseCode: "",
    name: "",
    phaseObjective: null,
    entryCriteria: null,
    exitCriteria: null,
    targetDurationSec: null,
    maxDurationSec: null,
    targetSetpoints: [],
    allowedManipulatedTags: [],
  };
}

function PhaseFields({
  draft,
  setDraft,
  readOnly,
}: {
  draft: RecipePhaseRequest;
  setDraft: (fn: (d: RecipePhaseRequest) => RecipePhaseRequest) => void;
  readOnly: boolean;
}) {
  return (
    <div className="grid gap-2 sm:grid-cols-2">
      <Field
        label="Sequence"
        value={String(draft.sequenceOrder)}
        readOnly={readOnly}
        onChange={(v) => setDraft((d) => ({ ...d, sequenceOrder: Number(v) || 0 }))}
      />
      <Field
        label="Phase code"
        value={draft.phaseCode}
        readOnly={readOnly}
        onChange={(v) => setDraft((d) => ({ ...d, phaseCode: v }))}
      />
      <Field
        label="Name"
        value={draft.name}
        readOnly={readOnly}
        onChange={(v) => setDraft((d) => ({ ...d, name: v }))}
      />
      <Field
        label="Allowed MV tags (comma-separated)"
        value={draft.allowedManipulatedTags.join(",")}
        readOnly={readOnly}
        onChange={(v) =>
          setDraft((d) => ({
            ...d,
            allowedManipulatedTags: v
              .split(",")
              .map((s) => s.trim())
              .filter(Boolean),
          }))
        }
      />
    </div>
  );
}

function Field({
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
    <div className="space-y-1 sm:col-span-2">
      <Label>{label}</Label>
      <Input value={value} disabled={readOnly} onChange={(e) => onChange(e.target.value)} />
    </div>
  );
}