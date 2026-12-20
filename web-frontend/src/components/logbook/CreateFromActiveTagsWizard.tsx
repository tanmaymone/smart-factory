"use client";

import { useEffect, useState } from "react";
import { CommandButtonWithInfo } from "@/components/help/CommandButtonWithInfo";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import {
  createParametersFromActiveTags,
  fetchEligibleActiveTags,
} from "@/lib/logbookApi";
import type { EligibleActiveTagResponse, LogbookEquipmentResponse } from "@/lib/logbookTypes";

export function CreateFromActiveTagsWizard({
  siteId,
  lineId,
  equipment,
  onDone,
}: {
  siteId: string;
  lineId: string;
  equipment: LogbookEquipmentResponse[];
  onDone: () => void;
}) {
  const [open, setOpen] = useState(false);
  const [tags, setTags] = useState<EligibleActiveTagResponse[]>([]);
  const [selected, setSelected] = useState<Set<string>>(new Set());
  const [equipmentId, setEquipmentId] = useState("");
  const [businessId, setBusinessId] = useState("");
  const [areaName, setAreaName] = useState("");
  const [message, setMessage] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  useEffect(() => {
    if (!open) return;
    void fetchEligibleActiveTags(siteId, lineId)
      .then(setTags)
      .catch((err) => setMessage(err instanceof Error ? err.message : "Load failed"));
  }, [lineId, open, siteId]);

  if (!open) {
    return (
      <Button type="button" size="sm" onClick={() => setOpen(true)}>
        Create from ACTIVE tags
      </Button>
    );
  }

  const submit = async () => {
    if (selected.size === 0) {
      setMessage("Select at least one tag.");
      return;
    }
  if (!equipmentId && !businessId.trim()) {
      setMessage("Pick equipment or enter a business id.");
      return;
    }
    setBusy(true);
    setMessage(null);
    try {
      const result = await createParametersFromActiveTags({
        siteId,
        lineId,
        equipmentId: equipmentId || undefined,
        equipmentBusinessId: businessId.trim() || undefined,
        areaName: areaName.trim() || undefined,
        items: [...selected].map((tagId) => {
          const tag = tags.find((t) => t.tagId === tagId);
          return { tagId, parameterName: tag?.suggestedParameterName, unit: tag?.unit ?? undefined };
        }),
      });
      setMessage(
        `Created ${result.parametersCreated}, updated ${result.parametersUpdated} on ${result.equipmentBusinessId}.`,
      );
      onDone();
    } catch (err) {
      setMessage(err instanceof Error ? err.message : "Create failed");
    } finally {
      setBusy(false);
    }
  };

  return (
    <div className="rounded-md border border-border bg-card p-4">
      <div className="mb-3 flex items-center justify-between gap-2">
        <p className="font-display text-sm uppercase tracking-wide text-foreground">Create from ACTIVE tags</p>
        <Button type="button" size="sm" variant="ghost" onClick={() => setOpen(false)}>
          Close
        </Button>
      </div>
      <p className="mb-2 text-xs text-muted-foreground">
        Scope {siteId} / {lineId} · {tags.length} ACTIVE tags
      </p>
      <div className="mb-3 grid gap-2 sm:grid-cols-2">
        <select
          className="rounded-md border border-border bg-background px-2 py-1.5 text-sm"
          value={equipmentId}
          onChange={(e) => setEquipmentId(e.target.value)}
        >
          <option value="">New or existing equipment…</option>
          {equipment.map((eq) => (
            <option key={eq.id} value={eq.id}>
              {eq.businessId}
            </option>
          ))}
        </select>
        <Input value={businessId} onChange={(e) => setBusinessId(e.target.value)} placeholder="Equipment business id" />
        <Input value={areaName} onChange={(e) => setAreaName(e.target.value)} placeholder="Area (optional)" />
      </div>
      <ul className="mb-3 max-h-48 space-y-1 overflow-y-auto text-sm">
        {tags.map((tag) => (
          <li key={tag.tagId}>
            <label className="flex cursor-pointer items-center gap-2">
              <input
                type="checkbox"
                checked={selected.has(tag.tagId)}
                onChange={(e) => {
                  setSelected((prev) => {
                    const next = new Set(prev);
                    if (e.target.checked) next.add(tag.tagId);
                    else next.delete(tag.tagId);
                    return next;
                  });
                }}
              />
              <span className="font-mono">{tag.tagCode}</span>
              <span className="text-muted-foreground">
                {tag.unit ?? "—"} · linked {tag.alreadyLinkedCount}
              </span>
            </label>
          </li>
        ))}
      </ul>
      <div className="flex gap-2">
        <CommandButtonWithInfo termId="logbook.wizard-create-equipment">
          <Button type="button" size="sm" disabled={busy} onClick={() => void submit()}>
            Create parameters
          </Button>
        </CommandButtonWithInfo>
      </div>
      {message ? <p className="mt-2 text-sm text-muted-foreground">{message}</p> : null}
    </div>
  );
}