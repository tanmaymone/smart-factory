"use client";

import { useState } from "react";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { Textarea } from "@/components/ui/textarea";
import type { LineProcessProfileResponse, LineProcessProfileUpsertRequest } from "@/lib/recipeTypes";
import type { RecipeApiError } from "@/lib/recipeApi";
import {
  lineProcessProfileEmptyHint,
  resolveEntityLabels,
  saveLineProcessProfileLabel,
  type ResolvedEntityLabels,
} from "@/lib/entityLabels";

export function LineProcessProfileForm({
  profile,
  notConfigured,
  canWrite,
  saving,
  saveError,
  entityLabels = resolveEntityLabels(null),
  onSave,
}: {
  profile: LineProcessProfileUpsertRequest;
  notConfigured: boolean;
  canWrite: boolean;
  saving: boolean;
  saveError: RecipeApiError | null;
  entityLabels?: ResolvedEntityLabels;
  onSave: (body: LineProcessProfileUpsertRequest) => void;
}) {
  const [draft, setDraft] = useState(profile);
  const meta = profile as Partial<LineProcessProfileResponse>;

  return (
    <form
      className="flex flex-col gap-4 rounded-lg border border-border bg-card p-4"
      onSubmit={(e) => {
        e.preventDefault();
        onSave(draft);
      }}
    >
      {notConfigured ? (
        <p className="text-sm text-muted-foreground" data-testid="profile-not-configured">
          {lineProcessProfileEmptyHint(entityLabels)}
        </p>
      ) : null}
      {meta.updatedAt ? (
        <p className="text-compact text-muted-foreground">
          Updated {meta.updatedAt} · owner {meta.ownerActorId ?? "—"}
        </p>
      ) : null}
      <div className="grid gap-3 sm:grid-cols-2">
        <ProfileField
          label="Process type"
          value={draft.processType}
          onChange={(v) => setDraft((p) => ({ ...p, processType: v }))}
          disabled={!canWrite}
        />
        <ProfileTextArea
          label="Unit operations"
          value={draft.unitOperations ?? ""}
          onChange={(v) => setDraft((p) => ({ ...p, unitOperations: v || null }))}
          disabled={!canWrite}
        />
        <ProfileTextArea
          label="Utilities summary"
          value={draft.utilitiesSummary ?? ""}
          onChange={(v) => setDraft((p) => ({ ...p, utilitiesSummary: v || null }))}
          disabled={!canWrite}
        />
        <ProfileTextArea
          label="Vessel constraints"
          value={draft.vesselConstraints ?? ""}
          onChange={(v) => setDraft((p) => ({ ...p, vesselConstraints: v || null }))}
          disabled={!canWrite}
        />
        <ProfileTextArea
          label="Safety notes"
          value={draft.safetyNotes ?? ""}
          onChange={(v) => setDraft((p) => ({ ...p, safetyNotes: v || null }))}
          disabled={!canWrite}
        />
      </div>
      {saveError ? (
        <p className="text-sm text-rose-400" role="alert">
          {saveError.code}: {saveError.message}
        </p>
      ) : null}
      {canWrite ? (
        <Button type="submit" disabled={saving}>
          {saveLineProcessProfileLabel(entityLabels)}
        </Button>
      ) : null}
    </form>
  );
}

function ProfileField({
  label,
  value,
  onChange,
  disabled,
}: {
  label: string;
  value: string;
  onChange: (v: string) => void;
  disabled: boolean;
}) {
  return (
    <div className="space-y-1">
      <Label>{label}</Label>
      <Input value={value} disabled={disabled} onChange={(e) => onChange(e.target.value)} />
    </div>
  );
}

function ProfileTextArea({
  label,
  value,
  onChange,
  disabled,
}: {
  label: string;
  value: string;
  onChange: (v: string) => void;
  disabled: boolean;
}) {
  return (
    <div className="space-y-1 sm:col-span-2">
      <Label>{label}</Label>
      <Textarea
        value={value}
        disabled={disabled}
        rows={3}
        onChange={(e) => onChange(e.target.value)}
      />
    </div>
  );
}