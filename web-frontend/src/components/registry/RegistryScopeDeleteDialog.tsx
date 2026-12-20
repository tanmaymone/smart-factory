"use client";

import { useEffect, useState } from "react";
import { CommandButtonWithInfo } from "@/components/help/CommandButtonWithInfo";
import { Button } from "@/components/ui/button";
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogFooter,
  DialogHeader,
  DialogTitle,
} from "@/components/ui/dialog";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import {
  clearRegistryDemoData,
  deleteRegistryLine,
  deleteRegistrySite,
  previewLineDelete,
  previewSiteDelete,
} from "@/lib/registryApi";
import {
  deleteLineDialogTitle,
  deleteSiteDialogTitle,
  edgeOnlineForScopeMessage,
  resolveEntityLabels,
  type ResolvedEntityLabels,
} from "@/lib/entityLabels";
import {
  registryDeleteConfirmEnabled,
  registryDeleteImpactSentence,
} from "@/lib/registryDeleteImpact";
import type { RegistryDeletePreview } from "@/lib/types";

export type ScopeDeleteTarget =
  | { kind: "site"; siteCode: string }
  | { kind: "line"; siteCode: string; lineCode: string }
  | { kind: "demo" };

type Props = {
  open: boolean;
  target: ScopeDeleteTarget | null;
  entityLabels?: ResolvedEntityLabels;
  onOpenChange: (open: boolean) => void;
  onDeleted: () => void | Promise<void>;
};

export function RegistryScopeDeleteDialog({
  open,
  target,
  entityLabels = resolveEntityLabels(null),
  onOpenChange,
  onDeleted,
}: Props) {
  const [preview, setPreview] = useState<RegistryDeletePreview | null>(null);
  const [loading, setLoading] = useState(false);
  const [submitting, setSubmitting] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [typed, setTyped] = useState("");

  const confirmCode =
    target?.kind === "demo"
      ? "CLEAR DEMO"
      : target?.kind === "line"
        ? target.lineCode
        : target?.kind === "site"
          ? target.siteCode
          : "";

  useEffect(() => {
    if (!open || !target) {
      setPreview(null);
      setTyped("");
      setError(null);
      return;
    }
    const controller = new AbortController();
    setLoading(true);
    setError(null);
  const load = async () => {
      try {
        if (target.kind === "demo") {
          const indore = await previewSiteDelete("INDORE", controller.signal).catch(() => null);
          const pune = await previewSiteDelete("PUNE", controller.signal).catch(() => null);
          const blockers = [...new Set([...(indore?.blockers ?? []), ...(pune?.blockers ?? [])])];
          const merged: RegistryDeletePreview = {
            siteCode: "INDORE",
            lineCode: null,
            lifecycle: "ACTIVE",
            lineCount: (indore?.lineCount ?? 0) + (pune?.lineCount ?? 0),
            tagCount: (indore?.tagCount ?? 0) + (pune?.tagCount ?? 0),
            activeEdgeTokenCount:
              (indore?.activeEdgeTokenCount ?? 0) + (pune?.activeEdgeTokenCount ?? 0),
            edgeOnline: Boolean(indore?.edgeOnline || pune?.edgeOnline),
            logbookReadingCount: 0,
            hmiScreenCount: (indore?.hmiScreenCount ?? 0) + (pune?.hmiScreenCount ?? 0),
            shiftReportScheduleCount:
              (indore?.shiftReportScheduleCount ?? 0) + (pune?.shiftReportScheduleCount ?? 0),
            recipeCount: (indore?.recipeCount ?? 0) + (pune?.recipeCount ?? 0),
            blockers,
          };
          setPreview(merged);
        } else if (target.kind === "site") {
          setPreview(await previewSiteDelete(target.siteCode, controller.signal));
        } else {
          setPreview(await previewLineDelete(target.siteCode, target.lineCode, controller.signal));
        }
      } catch (err) {
        const message = err instanceof Error ? err.message : "Failed to load delete preview";
        setError(message);
        setPreview(null);
      } finally {
        setLoading(false);
      }
    };
    void load();
    return () => controller.abort();
  }, [open, target]);

  const confirmDisabled =
    !preview || !registryDeleteConfirmEnabled(preview, typed, confirmCode) || submitting;

  const onConfirm = async () => {
    if (!target || !preview) return;
    setSubmitting(true);
    setError(null);
    try {
      let result:
        | { ok: true }
        | { ok: false; status: number; error: { message: string } };
      if (target.kind === "demo") {
        result = await clearRegistryDemoData();
      } else if (target.kind === "site") {
        result = await deleteRegistrySite(target.siteCode);
      } else {
        result = await deleteRegistryLine(target.siteCode, target.lineCode);
      }
      if (!result.ok) {
        setError(result.error.message);
        return;
      }
      onOpenChange(false);
      await onDeleted();
    } finally {
      setSubmitting(false);
    }
  };

  const title =
    target?.kind === "demo"
      ? "Remove demo data"
      : target?.kind === "line"
        ? deleteLineDialogTitle(entityLabels, target.lineCode)
        : target?.kind === "site"
          ? deleteSiteDialogTitle(entityLabels, target.siteCode)
          : "Delete registry scope";

  return (
    <Dialog open={open} onOpenChange={onOpenChange}>
      <DialogContent className="border-border bg-card text-foreground sm:max-w-md">
        <DialogHeader>
          <DialogTitle>{title}</DialogTitle>
          <DialogDescription className="text-muted-foreground">
            This action cannot be undone for catalog rows. Telemetry history stays in TimescaleDB.
          </DialogDescription>
        </DialogHeader>
        {loading ? (
          <p className="text-sm text-muted-foreground">Loading impact summary…</p>
        ) : preview ? (
          <div className="flex flex-col gap-3 text-sm">
            <p className="text-foreground">
              {registryDeleteImpactSentence(
                preview,
                target?.kind === "demo" ? "demo" : target?.kind === "line" ? "line" : "site",
                entityLabels,
              )}
            </p>
            {preview.recipeCount > 0 ||
            preview.hmiScreenCount > 0 ||
            preview.shiftReportScheduleCount > 0 ? (
              <p className="text-muted-foreground">
                Also purges {preview.recipeCount} recipe
                {preview.recipeCount === 1 ? "" : "s"}
                {preview.hmiScreenCount > 0
                  ? `, ${preview.hmiScreenCount} HMI screen${preview.hmiScreenCount === 1 ? "" : "s"}`
                  : ""}
                {preview.shiftReportScheduleCount > 0
                  ? `, ${preview.shiftReportScheduleCount} shift report schedule${preview.shiftReportScheduleCount === 1 ? "" : "s"}`
                  : ""}
                .
              </p>
            ) : null}
            {preview.blockers.length > 0 ? (
              <ul className="list-inside list-disc text-amber-300">
                {preview.edgeOnline ? <li>{edgeOnlineForScopeMessage(entityLabels)}</li> : null}
                {preview.blockers.includes("REGISTRY_NOT_DRAFT") ? (
                  <li>Lifecycle must be DRAFT for hard delete (or use Remove demo data for seed sites).</li>
                ) : null}
                {preview.blockers.includes("LOGBOOK_HISTORY_EXISTS") ? (
                  <li>Logbook readings exist — archive instead.</li>
                ) : null}
              </ul>
            ) : null}
            <div className="flex flex-col gap-1.5">
              <Label htmlFor="scope-delete-confirm">
                Type <span className="font-mono text-foreground">{confirmCode}</span> to confirm
              </Label>
              <Input
                id="scope-delete-confirm"
                className="font-mono"
                value={typed}
                disabled={submitting}
                onChange={(event) => setTyped(event.target.value)}
              />
            </div>
          </div>
        ) : (
          <p className="text-sm text-rose-400">{error ?? "Preview unavailable."}</p>
        )}
        {error && preview ? <p className="text-sm text-rose-400">{error}</p> : null}
        <DialogFooter className="gap-2 sm:gap-0">
          <Button variant="secondary" disabled={submitting} onClick={() => onOpenChange(false)}>
            Cancel
          </Button>
          <CommandButtonWithInfo termId="registry.scope-delete">
            <Button
              variant="danger"
              disabled={confirmDisabled}
              onClick={() => void onConfirm()}
            >
              {submitting ? "Deleting…" : "Delete permanently"}
            </Button>
          </CommandButtonWithInfo>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  );
}