"use client";

import dynamic from "next/dynamic";
import { useEffect, useMemo, useRef, useState } from "react";
import { Maximize2, Minimize2 } from "lucide-react";
import type { EChartsOption } from "echarts";
import { InfoDisclosure } from "@/components/help/InfoDisclosure";
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogHeader,
  DialogTitle,
} from "@/components/ui/dialog";
import { StatusLedBadge, type StatusLedTone } from "@/components/ui/status-led-badge";
import { TelemetryHistoryControls } from "@/components/telemetry/TelemetryHistoryControls";
import {
  focusSlotForExtremum,
  TelemetryHistoryKpis,
} from "@/components/telemetry/TelemetryHistoryKpis";
import type { TelemetryHistoryChartHandle } from "@/components/telemetry/TelemetryHistoryChart";
import {
  scrollToFocusedSlot,
  TelemetryHistoryTable,
} from "@/components/telemetry/TelemetryHistoryTable";
import { fetchTelemetryHistory } from "@/lib/telemetryHistoryApi";
import { fetchTelemetryHistoryStats } from "@/lib/telemetryHistoryStatsApi";
import { buildTelemetryChartOption } from "@/lib/telemetryChartOption";
import type { HistoryView } from "@/lib/telemetryHistoryTypes";
import {
  buildBucketGrid,
  displayUnit,
  isEmptyBucketWindow,
  isTelemetryAnomaly,
  coarsenIntervalForSpan,
  pickFinerInterval,
  presetWindow,
  type TrendPreset,
  rawPointsToBuckets,
  resolveBrushWindow,
  resolveHeaderPill,
  slotForInstant,
  toTelemetryCsv,
} from "@/lib/telemetryHistoryModel";
import type {
  ChartLayers,
  TelemetryStatsPayload,
  TrendIntervalControl,
  TrendIntervalToken,
} from "@/lib/trendInterval";
import { intervalToMs } from "@/lib/trendInterval";
import { formatValue } from "@/lib/format";
import {
  isoToPlantDatetimeLocal,
  defaultTrendFromIso,
  defaultTrendToIso,
} from "@/lib/trendWindow";
import type { TelemetryRow } from "@/lib/types";
import { cn } from "@/lib/utils";

const TelemetryHistoryChart = dynamic(
  () =>
    import("@/components/telemetry/TelemetryHistoryChart").then((m) => m.TelemetryHistoryChart),
  { ssr: false },
);

type ActiveFetch =
  | { kind: "stats"; from: string; to: string; interval: TrendIntervalToken; zoomed: boolean }
  | { kind: "raw"; from: string; to: string; zoomed: boolean };

const DEFAULT_LAYERS: ChartLayers = { avg: true, envelope: true, sigma: true, limits: true };

function keepNativeTimePicker(event: { preventDefault: () => void }) {
  const active = document.activeElement;
  if (
    active instanceof HTMLInputElement &&
    (active.type === "datetime-local" || active.type === "date" || active.type === "time")
  ) {
    event.preventDefault();
  }
}

function summaryFromBuckets(
  from: string,
  to: string,
  interval: TrendIntervalToken,
  buckets: ReturnType<typeof rawPointsToBuckets>,
): TelemetryStatsPayload {
  const nums = buckets.flatMap((b) => (b.avg != null && Number.isFinite(b.avg) ? [b.avg] : []));
  const min = nums.length ? Math.min(...nums) : null;
  const max = nums.length ? Math.max(...nums) : null;
  const avg = nums.length ? nums.reduce((a, b) => a + b, 0) / nums.length : null;
  return {
    from,
    to,
    interval,
    sampleCount: nums.length,
    min,
    minAt: null,
    max,
    maxAt: null,
    avg,
    stdDev: null,
    badQualityCount: buckets.reduce((s, b) => s + b.badQualityCount, 0),
    buckets,
  };
}

export function TelemetryTrendSheet({
  open,
  onOpenChange,
  siteId,
  lineId,
  lineName,
  row,
}: {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  siteId: string;
  lineId: string;
  lineName: string;
  row: TelemetryRow | null;
}) {
  const tagKey = row ? `${siteId}|${lineId}|${row.tagCode}` : "";
  const [prevTagKey, setPrevTagKey] = useState(tagKey);
  const [fullscreen, setFullscreen] = useState(false);
  const [layers, setLayers] = useState<ChartLayers>(DEFAULT_LAYERS);
  const [anomaliesOnly, setAnomaliesOnly] = useState(false);
  const [focusedSlot, setFocusedSlot] = useState<string | null>(null);
  const [view, setView] = useState<HistoryView | null>(null);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [zoomFetch, setZoomFetch] = useState<ActiveFetch | null>(null);
  const [controlRange, setControlRange] = useState({
    from: defaultTrendFromIso(6),
    to: defaultTrendToIso(),
  });
  const [controlInterval, setControlInterval] = useState<TrendIntervalControl>("1m");
  const [activePreset, setActivePreset] = useState<TrendPreset | null>("6h");
  const rowRefs = useRef(new Map<string, HTMLTableRowElement>());
  const chartRef = useRef<TelemetryHistoryChartHandle>(null);
  const rowRef = useRef(row);
  const viewRef = useRef(view);
  rowRef.current = row;
  viewRef.current = view;

  if (prevTagKey !== tagKey) {
    setPrevTagKey(tagKey);
    setZoomFetch(null);
    setView(null);
    setError(null);
    setFocusedSlot(null);
    setLoading(false);
    setActivePreset("6h");
  }

  const controlFetch: ActiveFetch =
    controlInterval === "raw"
      ? { kind: "raw", from: controlRange.from, to: controlRange.to, zoomed: false }
      : {
          kind: "stats",
          from: controlRange.from,
          to: controlRange.to,
          interval: controlInterval,
          zoomed: false,
        };

  const activeFetch: ActiveFetch = zoomFetch ?? controlFetch;

  const intervalControlValue: TrendIntervalControl =
    zoomFetch?.kind === "raw"
      ? "raw"
      : zoomFetch?.kind === "stats"
        ? zoomFetch.interval
        : controlInterval;

  const handleIntervalChange = (next: TrendIntervalControl) => {
    setControlRange({ from: activeFetch.from, to: activeFetch.to });
    setActivePreset(null);
    setZoomFetch(null);
    setControlInterval(next);
  };

  const loadRawMinute = (window: { from: string; to: string }) => {
    setZoomFetch({ kind: "raw", from: window.from, to: window.to, zoomed: true });
  };

  const fetchKey = `${tagKey}|${activeFetch.kind}|${activeFetch.from}|${activeFetch.to}|${
    activeFetch.kind === "stats" ? activeFetch.interval : "raw"
  }`;

  useEffect(() => {
    const currentRow = rowRef.current;
    if (!open || !currentRow || currentRow.dataType === "BOOLEAN" || currentRow.dataType === "STRING") {
      setLoading(false);
      return;
    }
    const tagCode = currentRow.tagCode;
    const controller = new AbortController();
    if (viewRef.current == null) {
      setLoading(true);
    }
    setError(null);
    const run =
      activeFetch.kind === "raw"
        ? fetchTelemetryHistory(
            {
              siteId,
              lineId,
              tagCode,
              from: activeFetch.from,
              to: activeFetch.to,
              limit: 1000,
            },
            controller.signal,
          ).then((result) => {
            if (controller.signal.aborted) return;
            if (!result.ok) throw new Error(result.message);
            const sorted = [...result.points].sort((a, b) => Date.parse(a.time) - Date.parse(b.time));
            setView({ kind: "raw", from: activeFetch.from, to: activeFetch.to, points: sorted });
          })
        : fetchTelemetryHistoryStats(
            {
              siteId,
              lineId,
              tagCode,
              from: activeFetch.from,
              to: activeFetch.to,
              interval: activeFetch.interval,
            },
            controller.signal,
          ).then((result) => {
            if (controller.signal.aborted) return;
            if (!result.ok) throw new Error(result.message);
            setView({ kind: "buckets", stats: result.stats });
          });
    void run
      .catch((err: unknown) => {
        if (!controller.signal.aborted) {
          setError(err instanceof Error ? err.message : "Failed to load telemetry history");
        }
      })
      .finally(() => {
        if (!controller.signal.aborted) setLoading(false);
      });
    return () => controller.abort();
  }, [open, tagKey, siteId, lineId, fetchKey]);

  const unit = row ? displayUnit(row.unit) : "";
  const headerPill = row ? resolveHeaderPill(row) : { label: "—", tone: "degraded" as const };

  const displayStats: TelemetryStatsPayload | null = useMemo(() => {
    if (!view) return null;
    if (view.kind === "buckets") return view.stats;
    const buckets = rawPointsToBuckets(view.points);
    return summaryFromBuckets(view.from, view.to, "1m", buckets);
  }, [view]);

  const chartOption: EChartsOption | null = useMemo(() => {
    if (!view || !row) return null;
    return buildTelemetryChartOption({
      view,
      layers,
      focusedSlot,
      bounds: {
        warningLow: row.warningLow,
        warningHigh: row.warningHigh,
        criticalLow: row.criticalLow,
        criticalHigh: row.criticalHigh,
        minValue: row.minValue,
        maxValue: row.maxValue,
      },
      unit,
    });
  }, [
    view,
    layers,
    focusedSlot,
    row?.warningLow,
    row?.warningHigh,
    row?.criticalLow,
    row?.criticalHigh,
    row?.minValue,
    row?.maxValue,
    unit,
  ]);

  const intervalMs = view?.kind === "buckets" ? intervalToMs(view.stats.interval) : 60_000;

  const visibleFrom = activeFetch.from;
  const visibleTo = activeFetch.to;

  const handleBrushEnd = (coordRange: [number, number]) => {
    if (!view) return;
    const slots =
      view.kind === "buckets"
        ? buildBucketGrid(view.stats.from, view.stats.to, intervalMs, view.stats.buckets).slots
        : rawPointsToBuckets(view.points).map((b) => slotForInstant(b.time, 60_000));
    const mode =
      view.kind === "buckets"
        ? ({ kind: "buckets" as const, intervalMs })
        : ({ kind: "raw" as const });
    const window = resolveBrushWindow(coordRange, slots, mode);
    if (!window) return;
    const spanMs = Date.parse(window.to) - Date.parse(window.from);
    const finer = pickFinerInterval(spanMs);
    if (finer === "raw") {
      setZoomFetch({ kind: "raw", from: window.from, to: window.to, zoomed: true });
    } else {
      setZoomFetch({
        kind: "stats",
        from: window.from,
        to: window.to,
        interval: finer,
        zoomed: true,
      });
    }
  };

  if (!row) return null;

  const sheetClass = cn(
    "!left-auto !right-0 !top-0 z-50 flex h-dvh max-h-dvh w-full max-w-none !translate-x-0 !translate-y-0 flex-col overflow-hidden rounded-none border-border bg-card p-0 shadow-none",
    "border-l !inset-y-0",
    fullscreen
      ? "!inset-0 !left-0 !right-0 !w-screen max-w-none border"
      : "sm:w-[min(100vw,880px)] sm:max-w-[min(100vw,880px)]",
  );

  const pillTone: StatusLedTone =
    headerPill.tone === "ok"
      ? "good"
      : headerPill.tone === "warn"
        ? "warn"
        : headerPill.tone === "crit"
          ? "fault"
          : "idle";

  const emptyBucket =
    view?.kind === "buckets" && displayStats != null && isEmptyBucketWindow(displayStats);

  return (
    <Dialog open={open} onOpenChange={onOpenChange}>
      <DialogContent
        className={sheetClass}
        onFocusOutside={keepNativeTimePicker}
        onPointerDownOutside={keepNativeTimePicker}
      >
        <DialogHeader className="shrink-0 gap-2 border-b border-border px-4 py-3 pr-14">
          <div className="flex items-start justify-between gap-2">
            <DialogTitle className="flex items-center gap-2 font-display text-2xl font-semibold tracking-wide">
              {row.tagCode}
              <InfoDisclosure termId="trend.sheet" className="h-8 w-8" />
            </DialogTitle>
            <button
              type="button"
              className="rounded-sm border border-border p-1.5 text-muted-foreground hover:text-foreground"
              onClick={() => setFullscreen((f) => !f)}
              aria-label={fullscreen ? "Exit fullscreen" : "Fullscreen"}
            >
              {fullscreen ? <Minimize2 className="h-4 w-4" /> : <Maximize2 className="h-4 w-4" />}
            </button>
          </div>
          <div className="flex flex-wrap items-center gap-2 text-sm">
            <span className="font-mono tabular-nums text-cyan-400">
              {formatValue(row.value, unit)}
            </span>
            <StatusLedBadge tone={pillTone}>{headerPill.label}</StatusLedBadge>
          </div>
          <DialogDescription>
            {lineName} · {row.description} · Deadband {row.deadband ?? "—"}
          </DialogDescription>
        </DialogHeader>

        <div className="min-h-0 flex-1 overflow-x-hidden overflow-y-auto px-4 pb-4 pt-3">
        {row.dataType === "BOOLEAN" || row.dataType === "STRING" ? (
          <p className="text-sm text-muted-foreground">No numeric series for this tag.</p>
        ) : (
          <div className="flex min-w-0 flex-col gap-4">
            <TelemetryHistoryControls
              activePreset={zoomFetch ? null : activePreset}
              fromLocal={isoToPlantDatetimeLocal(visibleFrom)}
              toLocal={isoToPlantDatetimeLocal(visibleTo)}
              interval={intervalControlValue}
              layers={layers}
              anomaliesOnly={anomaliesOnly}
              zoomed={zoomFetch != null}
              onPreset={(p) => {
                const w = presetWindow(p);
                setZoomFetch(null);
                setActivePreset(p);
                setControlRange({ from: w.from, to: w.to });
                setControlInterval(w.interval);
              }}
              onApplyRange={(from, to) => {
                if (new Date(from).getTime() >= new Date(to).getTime()) {
                  setError("From must be before to.");
                  return;
                }
                setZoomFetch(null);
                setActivePreset(null);
                setControlRange({ from, to });
                if (intervalControlValue === "raw") {
                  setControlInterval("raw");
                } else {
                  const spanMs = Date.parse(to) - Date.parse(from);
                  setControlInterval(coarsenIntervalForSpan(intervalControlValue, spanMs));
                }
              }}
              onInterval={handleIntervalChange}
              onLayers={(patch) => setLayers((l) => ({ ...l, ...patch }))}
              onAnomaliesOnly={setAnomaliesOnly}
              onResetZoom={() => {
                setZoomFetch(null);
              }}
              onExport={() => {
                if (!displayStats) return;
                const exportRows = anomaliesOnly
                  ? displayStats.buckets.filter((b) => isTelemetryAnomaly(b, displayStats, row))
                  : displayStats.buckets;
                const blob = new Blob([toTelemetryCsv(exportRows)], { type: "text/csv;charset=utf-8" });
                const url = URL.createObjectURL(blob);
                const a = document.createElement("a");
                a.href = url;
                a.download = `telemetry-${row.tagCode}.csv`;
                a.click();
                URL.revokeObjectURL(url);
              }}
            />
            {loading && view == null ? (
              <p className="text-sm text-muted-foreground">Loading trend…</p>
            ) : null}
            {error ? <p className="text-sm text-amber-400">{error}</p> : null}
            {emptyBucket ? (
              <p className="text-sm text-muted-foreground">No numeric history in this window.</p>
            ) : null}
            {displayStats && chartOption && !emptyBucket ? (
              <div className="flex min-w-0 flex-col gap-4 pt-0.5">
                <TelemetryHistoryKpis
                  stats={displayStats}
                  unit={unit}
                  rawMode={view?.kind === "raw"}
                  onFocusMin={() => {
                    if (view?.kind !== "buckets") return;
                    const slot = focusSlotForExtremum(view.stats, "min");
                    setFocusedSlot(slot);
                    scrollToFocusedSlot(rowRefs, slot);
                  }}
                  onFocusMax={() => {
                    if (view?.kind !== "buckets") return;
                    const slot = focusSlotForExtremum(view.stats, "max");
                    setFocusedSlot(slot);
                    scrollToFocusedSlot(rowRefs, slot);
                  }}
                />
                <div className="flex flex-col gap-1">
                  <p className="text-xs text-muted-foreground">
                    Drag to zoom · ≤ 1m shows raw samples
                  </p>
                  {view?.kind === "raw" && view.points.length >= 1000 ? (
                    <p className="text-xs text-muted-foreground">Latest 1000 samples</p>
                  ) : null}
                </div>
                <div className="rounded-md border border-border bg-background/60 p-2">
                  <TelemetryHistoryChart
                    chartHandleRef={chartRef}
                    option={chartOption}
                    onBrushEnd={handleBrushEnd}
                    onPointClick={(idx) => {
                      if (view?.kind !== "buckets") return;
                      const { slots } = buildBucketGrid(
                        view.stats.from,
                        view.stats.to,
                        intervalMs,
                        view.stats.buckets,
                      );
                      const slot = slots[idx];
                      if (slot) {
                        setFocusedSlot(slot);
                        scrollToFocusedSlot(rowRefs, slot);
                      }
                    }}
                  />
                </div>
                {view ? (
                  <TelemetryHistoryTable
                    view={view}
                    stats={displayStats}
                    unit={unit}
                    intervalMs={intervalMs}
                    focusedSlot={focusedSlot}
                    anomaliesOnly={anomaliesOnly}
                    bounds={row}
                    onRowClick={(slot) => {
                      setFocusedSlot(slot);
                      scrollToFocusedSlot(rowRefs, slot);
                    }}
                    onInspectRawMinute={loadRawMinute}
                    onRowHover={(categoryIndex) => {
                      chartRef.current?.showTipAtCategoryIndex(categoryIndex);
                    }}
                    rowRefs={rowRefs}
                  />
                ) : null}
              </div>
            ) : null}
          </div>
        )}
        </div>
      </DialogContent>
    </Dialog>
  );
}