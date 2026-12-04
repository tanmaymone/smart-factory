"use client";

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
import { TagSemanticsImportDialog } from "@/components/recipe/TagSemanticsImportDialog";
import { deleteTagSemantics, upsertTagSemantics, type RecipeApiError } from "@/lib/recipeApi";
import type {
  ControlEffectDto,
  SignalRole,
  TagProcessSemanticsResponse,
  TagProcessSemanticsUpsertRequest,
} from "@/lib/recipeTypes";
import type { TagMapping } from "@/lib/types";

const ROLES: SignalRole[] = ["PV", "MV", "SP", "DISTURBANCE", "UTILITY"];

export function TagSemanticsPanel({
  siteId,
  lineId,
  semantics,
  tags,
  canWrite,
  onReload,
}: {
  siteId: string;
  lineId: string;
  semantics: TagProcessSemanticsResponse[];
  tags: TagMapping[];
  canWrite: boolean;
  onReload: () => void;
}) {
  const [importOpen, setImportOpen] = useState(false);
  const [editing, setEditing] = useState<TagProcessSemanticsResponse | null>(null);
  const [error, setError] = useState<RecipeApiError | null>(null);

  return (
    <section className="flex flex-col gap-4 rounded-lg border border-border bg-card p-4">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <h2 className="text-sm font-medium">Tag process semantics</h2>
        <div className="flex flex-wrap gap-2">
          <a
            className="text-sm text-cyan-400"
            href={`/api/recipes/context/tags/export?siteId=${encodeURIComponent(siteId)}&lineId=${encodeURIComponent(lineId)}&format=csv`}
          >
            Export CSV
          </a>
          <a
            className="text-sm text-cyan-400"
            href={`/api/recipes/context/tags/export?siteId=${encodeURIComponent(siteId)}&lineId=${encodeURIComponent(lineId)}&format=json`}
          >
            Export JSON
          </a>
          {canWrite ? (
            <Button type="button" size="sm" onClick={() => setImportOpen(true)}>
              Import
            </Button>
          ) : null}
        </div>
      </div>
      <table className="w-full text-sm">
        <thead className="text-compact text-muted-foreground">
          <tr>
            <th className="text-left">Tag</th>
            <th className="text-left">Role</th>
            <th className="text-left">Control effects</th>
            <th />
          </tr>
        </thead>
        <tbody>
          {semantics.map((row) => (
            <tr key={row.tagId} className="border-t border-border">
              <td className="font-mono py-2">{row.tagCode}</td>
              <td>{row.signalRole}</td>
              <td className="text-compact text-muted-foreground">
                {row.controlEffects
                  .map((c) => `${c.targetTagCode} ${c.direction}`)
                  .join(", ") || "—"}
              </td>
              <td>
                {canWrite ? (
                  <Button type="button" size="sm" variant="secondary" onClick={() => setEditing(row)}>
                    Edit
                  </Button>
                ) : null}
              </td>
            </tr>
          ))}
        </tbody>
      </table>
      {editing && canWrite ? (
        <SemanticsEditor
          initial={editing}
          tags={tags}
          onCancel={() => setEditing(null)}
          onSaved={() => {
            setEditing(null);
            onReload();
          }}
          onError={setError}
        />
      ) : null}
      {error ? (
        <p className="text-sm text-rose-400">
          {error.code}: {error.message}
        </p>
      ) : null}
      <TagSemanticsImportDialog
        open={importOpen}
        siteId={siteId}
        lineId={lineId}
        onOpenChange={setImportOpen}
        onImported={onReload}
      />
    </section>
  );
}

function SemanticsEditor({
  initial,
  tags,
  onCancel,
  onSaved,
  onError,
}: {
  initial: TagProcessSemanticsResponse;
  tags: TagMapping[];
  onCancel: () => void;
  onSaved: () => void;
  onError: (e: RecipeApiError) => void;
}) {
  const [draft, setDraft] = useState<TagProcessSemanticsUpsertRequest>({
    equipmentId: initial.equipmentId,
    equipmentLabel: initial.equipmentLabel,
    signalRole: initial.signalRole,
    controlEffects: initial.controlEffects,
    operatingNotes: initial.operatingNotes,
  });
  const [saving, setSaving] = useState(false);

  const save = async () => {
    setSaving(true);
    try {
      await upsertTagSemantics(initial.tagId, draft);
      onSaved();
    } catch (e) {
      onError(e as RecipeApiError);
    } finally {
      setSaving(false);
    }
  };

  const updateEffect = (index: number, patch: Partial<ControlEffectDto>) => {
    setDraft((d) => {
      const effects = [...d.controlEffects];
      effects[index] = { ...effects[index], ...patch };
      return { ...d, controlEffects: effects };
    });
  };

  return (
    <div className="rounded-md border border-border p-3" data-testid="semantics-editor">
      <p className="font-mono text-sm">{initial.tagCode}</p>
      <div className="mt-2 grid gap-2 sm:grid-cols-2">
        <RoleSelect
          label="Signal role"
          value={draft.signalRole}
          options={ROLES}
          onChange={(v) => setDraft((d) => ({ ...d, signalRole: v as SignalRole }))}
        />
        <div className="space-y-1">
          <Label>Equipment label</Label>
          <Input
            value={draft.equipmentLabel ?? ""}
            onChange={(e) =>
              setDraft((d) => ({ ...d, equipmentLabel: e.target.value || null }))
            }
          />
        </div>
      </div>
      <div className="mt-3 space-y-2">
        <Label>Control effects</Label>
        {draft.controlEffects.map((fx, i) => (
          <div key={i} className="flex flex-wrap gap-2">
            <Select
              value={fx.targetTagCode}
              onValueChange={(v) => updateEffect(i, { targetTagCode: v })}
            >
              <SelectTrigger className="w-40">
                <SelectValue placeholder="Target tag" />
              </SelectTrigger>
              <SelectContent>
                {tags.map((t) => (
                  <SelectItem key={t.id} value={t.tagCode}>
                    {t.tagCode}
                  </SelectItem>
                ))}
              </SelectContent>
            </Select>
            <Select
              value={fx.direction}
              onValueChange={(v) =>
                updateEffect(i, { direction: v as ControlEffectDto["direction"] })
              }
            >
              <SelectTrigger className="w-28">
                <SelectValue />
              </SelectTrigger>
              <SelectContent>
                <SelectItem value="DIRECT">DIRECT</SelectItem>
                <SelectItem value="INVERSE">INVERSE</SelectItem>
              </SelectContent>
            </Select>
          </div>
        ))}
        <Button
          type="button"
          size="sm"
          variant="secondary"
          onClick={() =>
            setDraft((d) => ({
              ...d,
              controlEffects: [
                ...d.controlEffects,
                { targetTagCode: tags[0]?.tagCode ?? "", direction: "DIRECT", deadTimeSec: null, gainNote: null },
              ],
            }))
          }
        >
          Add effect
        </Button>
      </div>
      <div className="mt-3 flex gap-2">
        <Button type="button" disabled={saving} onClick={() => void save()}>
          Save semantics
        </Button>
        <Button
          type="button"
          variant="danger"
          onClick={() =>
            void deleteTagSemantics(initial.tagId).then(onSaved).catch((e) => onError(e as RecipeApiError))
          }
        >
          Delete
        </Button>
        <Button type="button" variant="secondary" onClick={onCancel}>
          Cancel
        </Button>
      </div>
    </div>
  );
}

function RoleSelect({
  label,
  value,
  options,
  onChange,
}: {
  label: string;
  value: string;
  options: readonly string[];
  onChange: (v: string) => void;
}) {
  return (
    <div className="space-y-1">
      <Label>{label}</Label>
      <Select value={value} onValueChange={onChange}>
        <SelectTrigger>
          <SelectValue />
        </SelectTrigger>
        <SelectContent>
          {options.map((o) => (
            <SelectItem key={o} value={o}>
              {o}
            </SelectItem>
          ))}
        </SelectContent>
      </Select>
    </div>
  );
}