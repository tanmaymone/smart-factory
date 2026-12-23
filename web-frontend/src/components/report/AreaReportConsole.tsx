"use client";

import Link from "next/link";
import { useCallback, useEffect, useMemo, useState } from "react";
import { ConsoleHeader, ConsoleHeaderFallback } from "@/components/ConsoleHeader";
import { ConsolePageTitle } from "@/components/ConsolePageTitle";
import { PageTitleWithInfo } from "@/components/help/PageTitleWithInfo";
import { CommandButtonWithInfo } from "@/components/help/CommandButtonWithInfo";
import { InfoDisclosure } from "@/components/help/InfoDisclosure";
import { Button } from "@/components/ui/button";
import { useRegistryCatalogSelection } from "@/hooks/useRegistryCatalogSelection";
import { useAuth } from "@/components/AuthProvider";
import { canAdminReports, canReadReports } from "@/lib/authPolicy";
import { downloadAreaReport, previewAreaReport, siteLogoUrl } from "@/lib/reportApi";
import type { AreaReportPreviewResponse, ReportFileFormat } from "@/lib/reportTypes";

export function AreaReportConsole() {
  const {
    selection,
    catalog,
    catalogLoading,
    hasValidLineSelection,
    replaceSelection,
  } = useRegistryCatalogSelection();
  const { state } = useAuth();
  const role = state.status === "authenticated" ? state.user.role : null;
  const canRead = canReadReports(role);
  const admin = canAdminReports(role);
  const [interval, setInterval] = useState("AUTO");
  const [preview, setPreview] = useState<AreaReportPreviewResponse | null>(null);
  const [message, setMessage] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  const previewRequest = useMemo(() => {
    if (!hasValidLineSelection) return null;
    const to = new Date();
    const from = new Date(to.getTime() - 8 * 60 * 60 * 1000);
    return {
      siteId: selection.siteId,
      lineId: selection.lineId,
      reportScope: "REGISTERED_ONLY" as const,
      from: from.toISOString(),
      to: to.toISOString(),
      interval,
    };
  }, [hasValidLineSelection, interval, selection.lineId, selection.siteId]);

  const refreshPreview = useCallback(async () => {
    if (!previewRequest) return;
    setBusy(true);
    setMessage(null);
    try {
      setPreview(await previewAreaReport(previewRequest));
    } catch (err) {
      setPreview(null);
      setMessage(err instanceof Error ? err.message : "Preview failed");
    } finally {
      setBusy(false);
    }
  }, [previewRequest]);

  useEffect(() => {
    if (!previewRequest) return;
    void refreshPreview();
  }, [previewRequest, refreshPreview]);

  const download = async (format: ReportFileFormat) => {
    if (!previewRequest) return;
    setBusy(true);
    try {
      const blob = await downloadAreaReport({ ...previewRequest, format });
      const url = URL.createObjectURL(blob);
      const a = document.createElement("a");
      a.href = url;
      a.download = `area-report.${format === "PDF" ? "pdf" : format === "XLSX" ? "xlsx" : "csv"}`;
      a.click();
      URL.revokeObjectURL(url);
    } catch (err) {
      setMessage(err instanceof Error ? err.message : "Download failed");
    } finally {
      setBusy(false);
    }
  };

  if (!canRead) {
    return (
      <div className="rounded-md border border-border bg-card p-6 text-sm text-muted-foreground">
        Sign in with a console role to view area reports.
      </div>
    );
  }

  const formatsHref = `/reports/formats?siteId=${encodeURIComponent(selection.siteId)}&lineId=${encodeURIComponent(selection.lineId)}`;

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
      <PageTitleWithInfo termId="logbook.area-reports.title">
        <ConsolePageTitle
          aside={
            admin ? (
              <Link href={formatsHref} className="text-sm font-medium text-muted-foreground hover:text-foreground">
                Report formats
              </Link>
            ) : undefined
          }
        >
          Area reports
        </ConsolePageTitle>
      </PageTitleWithInfo>
      {!hasValidLineSelection ? (
        <p className="text-sm text-muted-foreground">Select a site and line in the header.</p>
      ) : (
        <div className="space-y-4 rounded-md border border-border bg-card p-4">
          <div className="flex flex-wrap gap-3">
            <label className="text-sm text-muted-foreground">
              Interval
              <select
                className="ml-2 rounded-md border border-border bg-background px-2 py-1 text-sm"
                value={interval}
                onChange={(e) => setInterval(e.target.value)}
              >
                <option value="AUTO">AUTO</option>
                <option value="1m">1m</option>
                <option value="15m">15m</option>
                <option value="1h">1h</option>
              </select>
            </label>
            <Button type="button" variant="secondary" disabled={busy} onClick={() => void refreshPreview()}>
              Refresh preview
            </Button>
          </div>
          {message ? (
            <p className="text-sm text-amber-400">
              {message}
              {admin && message.includes("REPORT_FORMAT_NOT_PUBLISHED") ? (
                <>
                  {" "}
                  <Link href={formatsHref} className="underline">
                    Open format wizard
                  </Link>
                </>
              ) : null}
            </p>
          ) : null}
          {preview ? <ReportHeaderPreview preview={preview} siteId={selection.siteId} /> : null}
          <div className="flex flex-wrap items-center gap-2">
            <CommandButtonWithInfo
              termId="logbook.report-download"
              suppressAdjacentIcon
              showDisclosure={false}
            >
              <Button type="button" disabled={busy || !preview} onClick={() => void download("PDF")}>
                Download PDF
              </Button>
            </CommandButtonWithInfo>
            <CommandButtonWithInfo
              termId="logbook.report-download"
              suppressAdjacentIcon
              showDisclosure={false}
            >
              <Button
                type="button"
                disabled={busy || !preview}
                variant="secondary"
                onClick={() => void download("XLSX")}
              >
                Download XLSX
              </Button>
            </CommandButtonWithInfo>
            <CommandButtonWithInfo
              termId="logbook.report-download"
              suppressAdjacentIcon
              showDisclosure={false}
            >
              <Button
                type="button"
                disabled={busy || !preview}
                variant="secondary"
                onClick={() => void download("CSV")}
              >
                Download CSV
              </Button>
            </CommandButtonWithInfo>
            <InfoDisclosure termId="logbook.report-download" className="h-6 w-6 shrink-0" />
          </div>
        </div>
      )}
    </div>
  );
}

export function AreaReportConsoleFallback() {
  return (
    <div className="space-y-6">
      <ConsoleHeaderFallback />
      <p className="text-sm text-muted-foreground">Loading area reports…</p>
    </div>
  );
}

function ReportHeaderPreview({
  preview,
  siteId,
}: {
  preview: AreaReportPreviewResponse;
  siteId: string;
}) {
  return (
    <div className="grid gap-2 border border-border p-3 text-sm md:grid-cols-2">
      <div className="flex items-start gap-3">
        {preview.logoPresent ? (
          // eslint-disable-next-line @next/next/no-img-element
          <img src={siteLogoUrl(siteId)} alt="" className="h-12 w-12 object-contain" />
        ) : null}
        <div>
          <p className="font-display text-compact tracking-wide">{preview.plantName}</p>
          <p className="text-muted-foreground">{preview.reportCaption}</p>
        </div>
      </div>
      <dl className="mono grid grid-cols-2 gap-x-3 gap-y-1 text-compact tabular-nums slashed-zero">
        <dt className="text-muted-foreground">Doc No</dt>
        <dd>{preview.docNo ?? "—"}</dd>
        <dt className="text-muted-foreground">Rev.</dt>
        <dd>{preview.revNo}</dd>
        <dt className="text-muted-foreground">Interval</dt>
        <dd className="text-cyan-400">{preview.resolvedInterval}</dd>
        <dt className="text-muted-foreground">Columns</dt>
        <dd>{preview.registeredColumnCount}</dd>
      </dl>
      {preview.warnings.map((w) => (
        <p key={w.code} className="col-span-full text-xs text-amber-400">
          {w.message}
        </p>
      ))}
    </div>
  );
}