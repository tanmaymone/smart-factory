"use client";

import { useCallback, useEffect, useMemo, useState } from "react";
import {
  ConsoleHeader,
  ConsoleHeaderFallback,
} from "@/components/ConsoleHeader";
import { ConsolePageTitle } from "@/components/ConsolePageTitle";
import { InfoDisclosure } from "@/components/help/InfoDisclosure";
import { PageTitleWithInfo } from "@/components/help/PageTitleWithInfo";
import { CatalogNotice } from "@/components/CatalogNotice";
import { LogbookConsoleNav } from "@/components/logbook/LogbookConsoleNav";
import { LogbookCorrectionRequestModal } from "@/components/logbook/LogbookCorrectionRequestModal";
import { EvidenceReviewLine } from "@/components/logbook/EvidenceReviewLine";
import { LogbookMonitorEquipmentCard } from "@/components/logbook/LogbookMonitorEquipmentCard";
import {
  LogbookMonitorToolbar,
  type FeedFilter,
  type WindowPreset,
} from "@/components/logbook/LogbookMonitorToolbar";
import { LogbookParameterTrendSheet } from "@/components/logbook/LogbookParameterTrendSheet";
import { windowFromPreset, windowSpanValid } from "@/components/logbook/logbookMonitorWindow";
import { CommandButtonWithInfo } from "@/components/help/CommandButtonWithInfo";
import { Button } from "@/components/ui/button";
import { StatusLedBadge } from "@/components/ui/status-led-badge";
import { useRegistryCatalogSelection } from "@/hooks/useRegistryCatalogSelection";
import { useAuth } from "@/components/AuthProvider";
import { canReadLogbook, canWriteLogbook } from "@/lib/authPolicy";
import { fetchMonitorOverview } from "@/lib/logbookApi";
import type {
  LogbookMonitorOverviewResponse,
  MonitorEquipmentItem,
  MonitorParameterLatest,
  MonitorRecentReadingItem,
} from "@/lib/logbookTypes";
import { formatTimestamp } from "@/lib/format";
import { resolveEntityLabels } from "@/lib/entityLabels";
import {
  countMonitorPillMetrics,
  equipmentMatchesPill,
  filterEquipmentParameters,
  type MonitorAttentionPill,
} from "@/lib/logbookMonitorFilters";
import { LogbookEvidenceLightbox } from "@/components/logbook/LogbookEvidenceLightbox";
import { cn } from "@/lib/utils";

function paramToReading(
  equipment: MonitorEquipmentItem,
  param: MonitorParameterLatest,
): MonitorRecentReadingItem | null {
  if (!param.latestReadingId || !param.latestValueText) return null;
  return {
    readingId: param.latestReadingId,
    siteId: equipment.siteId,
    lineId: equipment.lineId,
    areaName: equipment.areaName,
    equipmentId: equipment.equipmentId,
    equipmentBusinessId: equipment.businessId,
    equipmentQrToken: equipment.qrToken,
    parameterId: param.parameterId,
    parameterName: param.parameterName,
    unit: param.unit,
    minValue: param.minValue,
    maxValue: param.maxValue,
    status: param.status === "no_reading" ? "ok" : param.status,
    valueText: param.latestValueText,
    valueNumeric: param.latestValueNumeric,
    recordedBy: param.recordedBy ?? "",
    recordedAt: param.recordedAt ?? "",
    hasEvidence: param.hasEvidence,
    evidenceUrl: param.evidenceUrl,
    evidenceReview: param.evidenceReview,
    unregistered: param.unregistered,
  };
}

export function LogbookMonitorConsole() {
  const {
    selection,
    catalog,
    catalogLoading,
    catalogError,
    hasValidLineSelection,
    replaceSelection,
    refreshCatalog,
  } = useRegistryCatalogSelection();
  const { state } = useAuth();
  const role = state.status === "authenticated" ? state.user.role : null;
  const [allLines, setAllLines] = useState(false);
  const [preset, setPreset] = useState<WindowPreset>("12h");
  const [customFrom, setCustomFrom] = useState("");
  const [customTo, setCustomTo] = useState("");
  const [tab, setTab] = useState<FeedFilter>("all");
  const [area, setArea] = useState("");
  const [search, setSearch] = useState("");
  const [overview, setOverview] = useState<LogbookMonitorOverviewResponse | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [trendEq, setTrendEq] = useState<MonitorEquipmentItem | null>(null);
  const [trendParam, setTrendParam] = useState<MonitorParameterLatest | null>(null);
  const [corrReading, setCorrReading] = useState<MonitorRecentReadingItem | null>(null);
  const [attentionPill, setAttentionPill] = useState<MonitorAttentionPill>(null);
  const [recentEvidence, setRecentEvidence] = useState<{
    url: string;
    review: MonitorRecentReadingItem["evidenceReview"];
  } | null>(null);
  const canWrite = canWriteLogbook(role);
  const entityLabels = resolveEntityLabels(selection.site);
  const scopeReady = Boolean(selection.siteId) && (allLines || hasValidLineSelection);
  const { from, to } = windowFromPreset(preset, customFrom, customTo);

  const load = useCallback(async () => {
    if (!scopeReady || !canReadLogbook(role)) return;
    const spanError = windowSpanValid(from, to);
    if (spanError) {
      setError(spanError);
      return;
    }
    setError(null);
    setOverview(
      await fetchMonitorOverview({
        siteId: selection.siteId,
        lineId: allLines ? undefined : selection.lineId,
        from,
        to,
      }),
    );
  }, [allLines, from, role, scopeReady, selection.lineId, selection.siteId, to]);

  useEffect(() => {
    if (!scopeReady || !canReadLogbook(role)) return undefined;
    const spanError = windowSpanValid(from, to);
    if (spanError) {
      setError(spanError);
      setOverview(null);
      return undefined;
    }
    setError(null);
    const controller = new AbortController();
    void fetchMonitorOverview(
      {
        siteId: selection.siteId,
        lineId: allLines ? undefined : selection.lineId,
        from,
        to,
      },
      controller.signal,
    )
      .then(setOverview)
      .catch((err) => setError(err instanceof Error ? err.message : "Load failed"));
    return () => controller.abort();
  }, [allLines, from, role, scopeReady, selection.lineId, selection.siteId, to]);

  const areas = useMemo(() => {
    const names = new Set<string>();
    overview?.equipment.forEach((e) => {
      if (e.areaName) names.add(e.areaName);
    });
    return [...names].sort();
  }, [overview]);

  const pillMetrics = useMemo(() => countMonitorPillMetrics(overview), [overview]);

  const equipment = useMemo(() => {
    if (!overview) return [];
    const q = search.trim().toLowerCase();
    return overview.equipment.filter((e) => {
      if (!equipmentMatchesPill(e, attentionPill)) return false;
      if (area && e.areaName !== area) return false;
      if (
        tab === "attention" &&
        !e.parameters.some(
          (p) => p.status === "out_of_range" || p.liveTelemetry?.discrepancyFlag === true,
        )
      ) {
        return false;
      }
      if (tab === "quiet" && !e.parameters.some((p) => p.status === "no_reading")) return false;
      if (!q) return true;
      if (e.businessId.toLowerCase().includes(q)) return true;
      return e.parameters.some((p) => p.parameterName.toLowerCase().includes(q));
    }).map((e) => filterEquipmentParameters(e, attentionPill));
  }, [area, attentionPill, overview, search, tab]);

  if (!canReadLogbook(role)) {
    return <p className="text-sm text-muted-foreground">Sign in with logbook read access.</p>;
  }

  const summary = overview?.summary;

  return (
    <div className="flex flex-col gap-4">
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
      <PageTitleWithInfo termId="logbook.monitor.title">
        <ConsolePageTitle>Round logbook monitor</ConsolePageTitle>
      </PageTitleWithInfo>
      <LogbookConsoleNav />
      <CatalogNotice
        catalogLoading={catalogLoading}
        catalogError={catalogError}
        hasValidLineSelection={allLines ? Boolean(selection.siteId) : hasValidLineSelection}
        siteId={selection.siteId}
        entityLabels={entityLabels}
        onRetry={() => void refreshCatalog()}
      />
      <LogbookMonitorToolbar
        entityLabels={entityLabels}
        allLines={allLines}
        onAllLines={setAllLines}
        preset={preset}
        onPreset={setPreset}
        customFrom={customFrom}
        customTo={customTo}
        onCustomFrom={setCustomFrom}
        onCustomTo={setCustomTo}
        tab={tab}
        onTab={setTab}
        area={area}
        areas={areas}
        onArea={setArea}
        search={search}
        onSearch={setSearch}
        onRefresh={() => void load()}
      />
      {error ? <p className="text-sm text-rose-400">{error}</p> : null}
      {summary ? (
        <div className="flex flex-col gap-2">
          <dl className="grid grid-cols-2 gap-2 text-sm sm:grid-cols-3">
            {[
              ["Readings", summary.readingsCount, null],
              ["Active operators", summary.operatorsCount, null],
            ].map(([label, value]) => (
              <div key={label as string} className="rounded-md border border-border bg-card p-3">
                <dt className="text-xs text-muted-foreground">{label}</dt>
                <dd className="font-mono text-lg tabular-nums slashed-zero">{value as number}</dd>
              </div>
            ))}
          </dl>
          <span className="text-xs font-medium text-muted-foreground">Click to filter</span>
          <div className="flex flex-wrap gap-2">
            {(
              [
                ["Out of range", "out_of_range", summary.outOfRangeCount],
                ["SCADA discrepancy", "discrepancy", summary.discrepancyCount],
                ["Evidence flagged", "evidence_not_ok", pillMetrics.evidenceNotOk],
                ["No reading", "no_reading", summary.noReadingCount],
                ["Unregistered", "unregistered", pillMetrics.unregistered],
              ] as const
            ).map(([label, pill, count]) => (
              <button
                key={pill}
                type="button"
                className={cn(
                  "rounded-md border px-3 py-2 text-left text-sm",
                  attentionPill === pill
                    ? "border-border-emphasis bg-muted text-foreground"
                    : "border-border bg-card text-muted-foreground hover:border-border-emphasis",
                )}
                onClick={() =>
                  setAttentionPill((current) => (current === pill ? null : pill))
                }
              >
                <span className="block text-compact">{label}</span>
                <span className="font-mono text-lg tabular-nums slashed-zero text-cyan-400">{count}</span>
              </button>
            ))}
          </div>
        </div>
      ) : null}
      <div className="grid gap-4 lg:grid-cols-2">
        {equipment.map((eq) => (
          <LogbookMonitorEquipmentCard
            key={eq.equipmentId}
            equipment={eq}
            canRequestCorrection={canWrite}
            onTrend={(param) => {
              setTrendEq(eq);
              setTrendParam(param);
            }}
            onRequestCorrection={(param) => {
              const item = paramToReading(eq, param);
              if (item) setCorrReading(item);
            }}
          />
        ))}
      </div>
      {overview?.recentReadings.length ? (
        <section className="rounded-md border border-border bg-card p-4">
          <h2 className="mb-3 text-sm font-semibold font-display tracking-wide">Recent readings</h2>
          <ul className="space-y-2 text-sm">
            {overview.recentReadings.map((row) => (
              <li
                key={row.readingId}
                className="flex flex-wrap items-center justify-between gap-2 border-t border-border pt-2 first:border-t-0 first:pt-0"
              >
                <div>
                  <p>
                    {row.equipmentBusinessId} · {row.parameterName}
                  </p>
                  <p className="font-mono text-cyan-400 tabular-nums slashed-zero">
                    {row.valueText}
                    {row.unit ? ` ${row.unit}` : ""}
                  </p>
                  <p className="text-xs text-muted-foreground">
                    {formatTimestamp(row.recordedAt)} · {row.recordedBy}
                  </p>
                  {row.hasEvidence && row.evidenceUrl ? (
                    <div className="mt-1 flex flex-col gap-1">
                      <button
                        type="button"
                        onClick={() =>
                          setRecentEvidence({ url: row.evidenceUrl!, review: row.evidenceReview })
                        }
                      >
                        {/* eslint-disable-next-line @next/next/no-img-element */}
                        <img
                          src={row.evidenceUrl}
                          alt="Evidence"
                          className="max-h-20 rounded border border-border object-contain"
                        />
                      </button>
                      <EvidenceReviewLine review={row.evidenceReview} />
                    </div>
                  ) : null}
                </div>
                <StatusLedBadge tone={row.status === "out_of_range" ? "warn" : "good"}>
                  {row.status.replaceAll("_", " ")}
                </StatusLedBadge>
                {canWrite ? (
                  <CommandButtonWithInfo termId="logbook.request-correction" showDisclosure={false}>
                    <Button type="button" size="sm" variant="secondary" onClick={() => setCorrReading(row)}>
                      Request correction
                    </Button>
                  </CommandButtonWithInfo>
                ) : null}
              </li>
            ))}
          </ul>
        </section>
      ) : null}
      <LogbookParameterTrendSheet
        open={Boolean(trendParam)}
        onOpenChange={(open) => {
          if (!open) {
            setTrendParam(null);
            setTrendEq(null);
          }
        }}
        equipment={trendEq}
        parameter={trendParam}
        from={from}
        to={to}
      />
      <LogbookEvidenceLightbox
        open={Boolean(recentEvidence)}
        onOpenChange={(open) => {
          if (!open) setRecentEvidence(null);
        }}
        evidenceUrl={recentEvidence?.url}
        evidenceReview={recentEvidence?.review}
      />
      <LogbookCorrectionRequestModal
        open={Boolean(corrReading)}
        onOpenChange={(open) => {
          if (!open) setCorrReading(null);
        }}
        reading={
          corrReading
            ? {
                readingId: corrReading.readingId,
                equipmentBusinessId: corrReading.equipmentBusinessId,
                parameterName: corrReading.parameterName,
                valueText: corrReading.valueText,
                unit: corrReading.unit,
              }
            : null
        }
        onSubmitted={() => void load()}
      />
    </div>
  );
}