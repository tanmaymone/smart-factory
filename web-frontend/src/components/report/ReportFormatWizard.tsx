"use client";

import Link from "next/link";
import { useCallback, useEffect, useState } from "react";
import { ConsoleHeader, ConsoleHeaderFallback } from "@/components/ConsoleHeader";
import { ConsolePageTitle } from "@/components/ConsolePageTitle";
import { PageTitleWithInfo } from "@/components/help/PageTitleWithInfo";
import { CommandButtonWithInfo } from "@/components/help/CommandButtonWithInfo";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { StatusLedBadge } from "@/components/ui/status-led-badge";
import { useRegistryCatalogSelection } from "@/hooks/useRegistryCatalogSelection";
import { useAuth } from "@/components/AuthProvider";
import { canAdminReports } from "@/lib/authPolicy";
import {
  createFormatDraft,
  draftFromVersion,
  listFormatSummaries,
  publishFormat,
} from "@/lib/reportApi";
import type { FormatVersionSummaryResponse } from "@/lib/reportTypes";

const REPORT_SCOPE = "REGISTERED_ONLY" as const;

export function ReportFormatWizardFallback() {
  return (
    <div className="space-y-6">
      <ConsoleHeaderFallback />
      <p className="text-sm text-muted-foreground">Loading report formats…</p>
    </div>
  );
}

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
  const [summaries, setSummaries] = useState<FormatVersionSummaryResponse[]>([]);
  const [docNo, setDocNo] = useState("AREA-RPT-01");
  const [effectiveDate, setEffectiveDate] = useState("2026-12-01");
  const [message, setMessage] = useState<string | null>(null);

  const reportsHref = `/reports?siteId=${encodeURIComponent(selection.siteId)}&lineId=${encodeURIComponent(selection.lineId)}`;

  const reload = useCallback(async () => {
    if (!hasValidLineSelection) return;
    setSummaries(await listFormatSummaries(selection.siteId, selection.lineId));
  }, [hasValidLineSelection, selection.lineId, selection.siteId]);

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
    if (!hasValidLineSelection) return;
    setMessage(null);
    try {
      await createFormatDraft({
        siteId: selection.siteId,
        lineId: selection.lineId,
        reportScope: REPORT_SCOPE,
      });
      await reload();
    } catch (err) {
      setMessage(err instanceof Error ? err.message : "Create failed");
    }
  };

  const publishDraft = async () => {
    const draft = summaries.find((s) => s.reportScope === REPORT_SCOPE && s.status === "DRAFT");
    if (!draft) {
      setMessage("No draft for registered telemetry reports");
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
        <ConsolePageTitle
          aside={
            <Link href={reportsHref} className="text-sm font-medium text-muted-foreground hover:text-foreground">
              Area reports
            </Link>
          }
        >
          Report format wizard
        </ConsolePageTitle>
      </PageTitleWithInfo>
      {!hasValidLineSelection ? (
        <p className="text-sm text-muted-foreground">Select site and line.</p>
      ) : (
        <div className="space-y-4 rounded-md border border-border bg-card p-4">
          <p className="text-sm text-muted-foreground">
            Formats apply to registered telemetry area reports for the selected line.
          </p>
          <div className="flex flex-wrap items-end gap-3">
            <CommandButtonWithInfo termId="logbook.report-format-draft" showDisclosure={false}>
              <Button type="button" onClick={() => void createDraft()}>
                Create draft
              </Button>
            </CommandButtonWithInfo>
          </div>
          <div className="flex flex-wrap gap-3">
            <Input value={docNo} onChange={(e) => setDocNo(e.target.value)} className="max-w-xs" />
            <Input
              type="date"
              value={effectiveDate}
              onChange={(e) => setEffectiveDate(e.target.value)}
              className="max-w-xs"
            />
            <CommandButtonWithInfo termId="logbook.report-format-publish">
              <Button type="button" onClick={() => void publishDraft()}>
                Publish draft
              </Button>
            </CommandButtonWithInfo>
          </div>
          {message ? <p className="text-sm text-muted-foreground">{message}</p> : null}
          <ul className="space-y-2 text-sm">
            {summaries
              .filter((s) => s.reportScope === REPORT_SCOPE)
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