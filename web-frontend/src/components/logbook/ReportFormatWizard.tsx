"use client";

import { useCallback, useEffect, useState } from "react";
import { ConsoleHeader, ConsoleHeaderFallback } from "@/components/ConsoleHeader";
import { ConsolePageTitle } from "@/components/ConsolePageTitle";
import { PageTitleWithInfo } from "@/components/help/PageTitleWithInfo";
import { LogbookConsoleNav } from "@/components/logbook/LogbookConsoleNav";
import { CommandButtonWithInfo } from "@/components/help/CommandButtonWithInfo";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { StatusLedBadge } from "@/components/ui/status-led-badge";
import { useRegistryCatalogSelection } from "@/hooks/useRegistryCatalogSelection";
import { useAuth } from "@/components/AuthProvider";
import { canAdminReports } from "@/lib/authPolicy";
import {
  createFormatDraft,
  createLogbookArea,
  draftFromVersion,
  listFormatSummaries,
  listReportAreas,
  publishFormat,
} from "@/lib/reportApi";
import type { AreaSummaryResponse, FormatVersionSummaryResponse, ReportScope } from "@/lib/reportTypes";

export function ReportFormatWizard() {
  const {
    selection,
    catalog,
    catalogLoading,
    hasValidLineSelection,
    replaceSelection,
  } = useRegistryCatalogSelection();
  const { state } = useAuth();
  const role = state.status === "authenticated" ? state.user.role : null;
  const admin = canAdminReports(role);
  const [areas, setAreas] = useState<AreaSummaryResponse[]>([]);
  const [areaId, setAreaId] = useState("");
  const [scope, setScope] = useState<ReportScope>("COMBINED");
  const [summaries, setSummaries] = useState<FormatVersionSummaryResponse[]>([]);
  const [docNo, setDocNo] = useState("LB-AREA-01");
  const [effectiveDate, setEffectiveDate] = useState("2026-12-01");
  const [message, setMessage] = useState<string | null>(null);
  const [newAreaName, setNewAreaName] = useState("");

  const reload = useCallback(async () => {
    if (!hasValidLineSelection) return;
    const list = await listReportAreas(selection.siteId, selection.lineId);
    setAreas(list);
    if (!areaId && list.length > 0) setAreaId(list[0].id);
    if (areaId) {
      setSummaries(await listFormatSummaries(selection.siteId, selection.lineId, areaId));
    }
  }, [areaId, hasValidLineSelection, selection.lineId, selection.siteId]);

  useEffect(() => {
    if (!admin) return;
    void reload().catch((err) => setMessage(err instanceof Error ? err.message : "Load failed"));
  }, [admin, reload]);

  if (!admin) {
    return (
      <div className="rounded-md border border-border bg-card p-6 text-sm text-muted-foreground">
        Onboarding admin required for report formats.
      </div>
    );
  }

  const createDraft = async () => {
    if (!hasValidLineSelection || !areaId) return;
    setMessage(null);
    try {
      await createFormatDraft({
        siteId: selection.siteId,
        lineId: selection.lineId,
        areaId,
        reportScope: scope,
      });
      await reload();
    } catch (err) {
      setMessage(err instanceof Error ? err.message : "Create failed");
    }
  };

  const publishDraft = async () => {
    const draft = summaries.find((s) => s.reportScope === scope && s.status === "DRAFT");
    if (!draft) {
      setMessage("No draft for this scope");
      return;
    }
    const detail = await publishFormat(draft.formatId, draft.versionId, {
      expectedDraftRevision: 1,
      docNo,
      effectiveDate,
    });
    setMessage(`Published Rev. ${detail.revNo}`);
    await reload();
  };

  const forkDraft = async (row: FormatVersionSummaryResponse) => {
    await draftFromVersion(row.formatId, row.versionId);
    await reload();
  };

  const addArea = async () => {
    if (!newAreaName.trim() || !hasValidLineSelection) return;
    await createLogbookArea(selection.siteId, selection.lineId, newAreaName.trim());
    setNewAreaName("");
    await reload();
  };

  return (
    <div className="space-y-6">
      {catalogLoading ? (
        <ConsoleHeaderFallback />
      ) : (
        <ConsoleHeader
          catalog={catalog}
          siteId={selection.siteId}
          lineId={selection.lineId}
          onSiteChange={(siteId) => replaceSelection(siteId, selection.lineId)}
          onLineChange={(lineId) => replaceSelection(selection.siteId, lineId)}
          showStream={false}
        />
      )}
      <PageTitleWithInfo termId="logbook.admin-only">
        <ConsolePageTitle>Report format wizard</ConsolePageTitle>
      </PageTitleWithInfo>
      <LogbookConsoleNav />
      {!hasValidLineSelection ? (
        <p className="text-sm text-muted-foreground">Select site and line.</p>
      ) : (
        <div className="space-y-4 rounded-md border border-border bg-card p-4">
          <div className="flex flex-wrap items-end gap-3">
            <label className="text-sm">
              Area
              <select
                className="mt-1 block rounded-md border border-border bg-background px-2 py-1 text-sm"
                value={areaId}
                onChange={(e) => setAreaId(e.target.value)}
              >
                {areas.map((a) => (
                  <option key={a.id} value={a.id}>
                    {a.name}
                  </option>
                ))}
              </select>
            </label>
            <label className="text-sm">
              Scope
              <select
                className="mt-1 block rounded-md border border-border bg-background px-2 py-1 text-sm"
                value={scope}
                onChange={(e) => setScope(e.target.value as ReportScope)}
              >
                <option value="MANUAL_ONLY">Manual</option>
                <option value="REGISTERED_ONLY">Registered</option>
                <option value="COMBINED">Combined</option>
              </select>
            </label>
            <CommandButtonWithInfo termId="logbook.report-format-draft" showDisclosure={false}>
              <Button type="button" onClick={() => void createDraft()}>
                Create draft
              </Button>
            </CommandButtonWithInfo>
          </div>
          <div className="flex flex-wrap gap-2">
            <Input value={newAreaName} onChange={(e) => setNewAreaName(e.target.value)} placeholder="New area name" className="max-w-xs" />
            <Button type="button" variant="secondary" onClick={() => void addArea()}>
              Add area
            </Button>
          </div>
          <div className="flex flex-wrap gap-3">
            <Input value={docNo} onChange={(e) => setDocNo(e.target.value)} className="max-w-xs" />
            <Input type="date" value={effectiveDate} onChange={(e) => setEffectiveDate(e.target.value)} className="max-w-xs" />
            <CommandButtonWithInfo termId="logbook.report-format-publish">
              <Button type="button" onClick={() => void publishDraft()}>
                Publish draft
              </Button>
            </CommandButtonWithInfo>
          </div>
          {message ? <p className="text-sm text-muted-foreground">{message}</p> : null}
          <ul className="space-y-2 text-sm">
            {summaries
              .filter((s) => s.reportScope === scope)
              .map((s) => (
                <li key={s.versionId} className="flex flex-wrap items-center gap-2 border border-border px-3 py-2">
                  <StatusLedBadge tone={s.status === "PUBLISHED" ? "good" : "idle"}>{s.status}</StatusLedBadge>
                  <span className="mono">
                    v{s.versionNumber} {s.revNo != null ? `Rev. ${s.revNo}` : "draft"}
                  </span>
                  {s.status !== "DRAFT" ? (
                    <Button type="button" size="sm" variant="secondary" onClick={() => void forkDraft(s)}>
                      New draft from revision
                    </Button>
                  ) : null}
                </li>
              ))}
          </ul>
        </div>
      )}
    </div>
  );
}