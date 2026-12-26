"use client";

import Link from "next/link";
import { useRef, useState } from "react";
import { RegistryEquipmentTemplateBar } from "@/components/registry/RegistryEquipmentTemplateBar";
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
import { Textarea } from "@/components/ui/textarea";
import { probeOpcUaTagRows } from "@/lib/onboardingActivate";
import { buildBatchRows } from "@/lib/onboardingBatch";
import { importTagsBatch, listRegistryTags } from "@/lib/registryApi";
import { parseTagImport } from "@/lib/onboardingTagImport";
import type { ProbeSubject } from "@/lib/onboardingProbe";
import { registryImportScopeDescription, type ResolvedEntityLabels } from "@/lib/entityLabels";
import type { TestedEndpointContext } from "@/lib/onboardingWizardState";
import type { TagMappingRequest } from "@/lib/types";

type Props = {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  siteId: string;
  lineId: string;
  entityLabels: ResolvedEntityLabels;
  testedEndpoint: TestedEndpointContext | null;
  onImported: () => void;
};

export function RegistryTagImportDialog({
  open,
  onOpenChange,
  siteId,
  lineId,
  entityLabels,
  testedEndpoint,
  onImported,
}: Props) {
  const fileRef = useRef<HTMLInputElement>(null);
  const [importText, setImportText] = useState("");
  const [drafts, setDrafts] = useState<TagMappingRequest[]>([]);
  const [parseError, setParseError] = useState<string | null>(null);
  const [notice, setNotice] = useState<{ tone: "ok" | "err"; text: string } | null>(null);
  const [busy, setBusy] = useState(false);
  const [probeSubjects, setProbeSubjects] = useState<Record<string, ProbeSubject>>({});

  const endpointUrl = testedEndpoint?.endpointUrl ?? "";
  const securityMode = testedEndpoint?.securityMode ?? "None";

  const applyText = (text: string) => {
    setImportText(text);
    const parsed = parseTagImport(text, {
      siteId,
      lineId,
      endpointUrl: endpointUrl || "",
    });
    if (parsed.error) {
      setParseError(parsed.error);
      setDrafts([]);
      return;
    }
    setParseError(null);
    setDrafts(parsed.drafts);
    setNotice(null);
    setProbeSubjects({});
  };

  const resetAndClose = () => {
    if (busy) return;
    setImportText("");
    setDrafts([]);
    setParseError(null);
    setNotice(null);
    setProbeSubjects({});
    onOpenChange(false);
  };

  const writableCount = drafts.filter((row) => row.writable).length;
  const types = [...new Set(drafts.map((row) => row.dataType))].join(", ") || "—";

  const probeDraftRows = async (): Promise<Record<string, ProbeSubject> | null> => {
    if (!testedEndpoint || drafts.length === 0) return null;
    const rows = drafts.map((draft) => ({
      tagCode: draft.tagCode.trim(),
      protocol: draft.protocol,
      externalAddress: draft.externalAddress,
      endpointUrl,
    }));
    setBusy(true);
    setNotice(null);
    const probed = await probeOpcUaTagRows(endpointUrl, securityMode, rows);
    setBusy(false);
    if (!probed.ok) {
      setNotice({ tone: "err", text: probed.message });
      return null;
    }
    setProbeSubjects(probed.subjects);
    setNotice({ tone: "ok", text: "Probe passed for parsed rows." });
    return probed.subjects;
  };

  const onSubmit = async () => {
    if (busy || drafts.length === 0 || parseError || !testedEndpoint) return;
    setBusy(true);
    setNotice(null);
    const existing = await listRegistryTags({ siteId, lineId });
    const byCode = Object.fromEntries(existing.map((tag) => [tag.tagCode.trim(), tag]));
    let subjects = probeSubjects;
    let built = buildBatchRows(
      drafts,
      { siteId, lineId, endpointUrl, securityMode },
      byCode,
      subjects,
    );
    if (!built.rows && built.error?.includes("Probe ")) {
      const freshSubjects = await probeDraftRows();
      if (!freshSubjects) {
        setBusy(false);
        return;
      }
      subjects = freshSubjects;
      built = buildBatchRows(
        drafts,
        { siteId, lineId, endpointUrl, securityMode },
        byCode,
        subjects,
      );
    }
    if (!built.rows) {
      setNotice({ tone: "err", text: built.error ?? "Import blocked." });
      setBusy(false);
      return;
    }
    const result = await importTagsBatch(built.rows);
    setBusy(false);
    if (!result.ok) {
      const failed = result.body?.failed;
      const created = result.body?.created ?? 0;
      const updated = result.body?.updated ?? 0;
      setNotice({
        tone: "err",
        text:
          result.error.message +
          (failed != null ? ` · failed ${failed}, created ${created}, updated ${updated}` : ""),
      });
      return;
    }
    const body = result.body;
    setNotice({
      tone: "ok",
      text: `Imported ${body.created ?? 0} new, ${body.updated ?? 0} updated.`,
    });
    onImported();
    resetAndClose();
  };

  const onboardingHref = `/onboarding?siteId=${encodeURIComponent(siteId)}&lineId=${encodeURIComponent(lineId)}`;

  return (
    <Dialog
      open={open}
      onOpenChange={(next) => {
        if (!next) resetAndClose();
        else onOpenChange(true);
      }}
    >
      <DialogContent className="max-w-2xl">
        <DialogHeader>
          <DialogTitle>Import tags</DialogTitle>
          <DialogDescription>
            {registryImportScopeDescription(entityLabels, siteId, lineId)}
          </DialogDescription>
        </DialogHeader>
        <div className="flex flex-col gap-3">
          {!testedEndpoint ? (
            <p className="text-sm text-secondary-foreground">
              Test the OPC UA endpoint in onboarding before importing.
              <Link className="ml-2 text-cyan-400" href={onboardingHref}>
                Open Onboarding
              </Link>
            </p>
          ) : (
            <p className="font-mono text-sm text-muted-foreground">
              Endpoint stamped on import:{" "}
              <span className="text-secondary-foreground">{endpointUrl}</span>
              {" · "}
              {securityMode}
            </p>
          )}
          <RegistryEquipmentTemplateBar
            siteId={siteId}
            lineId={lineId}
            endpointUrl={endpointUrl}
            disabled={busy || !testedEndpoint}
            draftCount={drafts.length}
            onImportText={applyText}
          />
          <div className="flex flex-wrap gap-2">
            <Button
              type="button"
              variant="secondary"
              size="sm"
              disabled={busy}
              onClick={() => fileRef.current?.click()}
            >
              Upload CSV/JSON
            </Button>
            <input
              ref={fileRef}
              type="file"
              accept=".csv,.json,.txt,text/csv,application/json"
              className="hidden"
              onChange={async (event) => {
                const file = event.target.files?.[0];
                event.target.value = "";
                if (!file) return;
                applyText(await file.text());
              }}
            />
          </div>
          <Textarea
            className="min-h-40 font-mono text-xs"
            disabled={busy || !testedEndpoint}
            value={importText}
            placeholder='[{"tagCode":"TEMP_101", ...}] or CSV with batch header'
            onChange={(event) => applyText(event.target.value)}
          />
          <p className="font-mono text-sm text-muted-foreground">
            Summary: {drafts.length} rows · types {types} · writable {writableCount}
          </p>
          {parseError ? <p className="text-sm text-rose-400">{parseError}</p> : null}
          {notice ? (
            <p className={notice.tone === "ok" ? "text-sm text-emerald-400" : "text-sm text-rose-400"}>
              {notice.text}
            </p>
          ) : null}
        </div>
        <DialogFooter className="flex-wrap gap-2 sm:justify-end">
          <Button variant="secondary" disabled={busy} onClick={resetAndClose}>
            Cancel
          </Button>
          <CommandButtonWithInfo termId="registry.commission-probe" showDisclosure={false}>
            <Button
              variant="secondary"
              disabled={busy || !testedEndpoint || drafts.length === 0 || parseError != null}
              onClick={() => void probeDraftRows()}
            >
              {busy ? "Probing…" : "Probe these tags"}
            </Button>
          </CommandButtonWithInfo>
          <CommandButtonWithInfo termId="registry.import-tags">
            <Button
              variant="default"
              disabled={busy || !testedEndpoint || drafts.length === 0 || parseError != null}
              onClick={() => void onSubmit()}
            >
              {busy ? "Importing…" : "Import"}
            </Button>
          </CommandButtonWithInfo>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  );
}