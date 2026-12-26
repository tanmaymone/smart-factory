import type { EChartsOption } from "echarts";
import type { HistoryView } from "@/lib/telemetryHistoryTypes";
import type { ChartLayers, TelemetryStatsBucket } from "@/lib/trendInterval";
import { intervalToMs } from "@/lib/trendInterval";
import {
  buildBucketGrid,
  rawPointsToBuckets,
  slotForInstant,
} from "@/lib/telemetryHistoryModel";
import type { TelemetryBounds } from "@/lib/telemetryHistoryTypes";

export type ChartBuildInput = {
  view: HistoryView;
  layers: ChartLayers;
  focusedSlot: string | null;
  bounds: TelemetryBounds;
  unit: string;
};

function degradedRuns(slots: string[], buckets: (TelemetryStatsBucket | null)[]): number[][] {
  const runs: number[][] = [];
  let start: number | null = null;
  for (let i = 0; i < slots.length; i++) {
    const bad = (buckets[i]?.badQualityCount ?? 0) > 0;
    if (bad && start == null) start = i;
    if (!bad && start != null) {
      runs.push([start, i - 1]);
      start = null;
    }
  }
  if (start != null) runs.push([start, slots.length - 1]);
  return runs;
}

const IST = "Asia/Kolkata";
const DAY_MS = 24 * 60 * 60 * 1000;

function windowSpanMs(view: HistoryView): number {
  if (view.kind === "buckets") {
    return Date.parse(view.stats.to) - Date.parse(view.stats.from);
  }
  return Date.parse(view.to) - Date.parse(view.from);
}

function formatCategoryAxisTick(isoSlot: string, longSpan: boolean): string {
  const ms = Date.parse(isoSlot);
  if (!Number.isFinite(ms)) return isoSlot;
  const d = new Date(ms);
  if (longSpan) {
    return new Intl.DateTimeFormat("en-IN", {
      timeZone: IST,
      day: "2-digit",
      month: "short",
      hour: "2-digit",
      minute: "2-digit",
      hour12: false,
    }).format(d);
  }
  return new Intl.DateTimeFormat("en-IN", {
    timeZone: IST,
    hour: "2-digit",
    minute: "2-digit",
    hour12: false,
  }).format(d);
}

export function buildTelemetryChartOption(input: ChartBuildInput): EChartsOption {
  const { view, layers, focusedSlot, bounds, unit } = input;
  let slots: string[] = [];
  let bucketRows: (TelemetryStatsBucket | null)[] = [];
  let intervalMs = 60_000;
  let summaryMin: number | null = null;
  let summaryMax: number | null = null;
  let minAt: string | null = null;
  let maxAt: string | null = null;

  if (view.kind === "buckets") {
    intervalMs = intervalToMs(view.stats.interval);
    const grid = buildBucketGrid(view.stats.from, view.stats.to, intervalMs, view.stats.buckets);
    slots = grid.slots;
    bucketRows = grid.rows;
    summaryMin = view.stats.min;
    summaryMax = view.stats.max;
    minAt = view.stats.minAt;
    maxAt = view.stats.maxAt;
  } else {
    const rawBuckets = rawPointsToBuckets(view.points);
    slots = rawBuckets.map((b) => slotForInstant(b.time, 60_000));
    bucketRows = rawBuckets;
    const nums = rawBuckets.flatMap((b) =>
      b.avg != null && Number.isFinite(b.avg) ? [b.avg] : [],
    );
    if (nums.length) {
      summaryMin = Math.min(...nums);
      summaryMax = Math.max(...nums);
    }
  }

  const avgData = bucketRows.map((b) => b?.avg ?? null);
  const minData = bucketRows.map((b) => b?.min ?? null);
  const maxData = bucketRows.map((b) => b?.max ?? null);
  const envelopeBase = minData;
  const envelopeSpan = bucketRows.map((b, i) => {
    const min = minData[i];
    const max = maxData[i];
    if (min == null || max == null) return null;
    return max - min;
  });
  const sigmaBase = bucketRows.map((b) => {
    if (b?.stdDev == null || b.stdDev <= 0 || b.avg == null) return null;
    return b.avg - b.stdDev;
  });
  const sigmaSpan = bucketRows.map((b) => {
    if (b?.stdDev == null || b.stdDev <= 0) return null;
    return 2 * b.stdDev;
  });

  const runs = degradedRuns(slots, bucketRows);
  const markLines: {
    yAxis: number;
    name: string;
    lineStyle: { color: string; type: "dashed" };
    label: { position: "insideEndTop"; color: string; fontSize: number };
  }[] = [];
  const addLine = (y: number | null, shortLabel: string, color: string) => {
    if (y == null || !Number.isFinite(y)) return;
    markLines.push({
      yAxis: y,
      name: shortLabel,
      lineStyle: { color, type: "dashed" },
      label: { position: "insideEndTop", color, fontSize: 10 },
    });
  };
  if (layers.limits) {
    addLine(bounds.criticalHigh, "CRIT HI", "#F43F5E");
    addLine(bounds.criticalLow, "CRIT LO", "#F43F5E");
    addLine(bounds.warningHigh, "WARN HI", "#F59E0B");
    addLine(bounds.warningLow, "WARN LO", "#F59E0B");
    addLine(bounds.maxValue, "MAX", "#F59E0B");
    addLine(bounds.minValue, "MIN", "#F59E0B");
  }

  const yCandidates: number[] = [];
  for (const v of [...avgData, ...minData, ...maxData, summaryMin, summaryMax]) {
    if (v != null && Number.isFinite(v)) yCandidates.push(v);
  }
  for (const line of markLines) yCandidates.push(line.yAxis);
  let yMin: number | undefined;
  let yMax: number | undefined;
  if (yCandidates.length > 0) {
    const lo = Math.min(...yCandidates);
    const hi = Math.max(...yCandidates);
    const pad = Math.max((hi - lo) * 0.08, (hi - lo) * 0.02 + 0.5, 0.5);
    yMin = lo - pad;
    yMax = hi + pad;
  }

  const longSpan = windowSpanMs(view) > DAY_MS;

  const series: EChartsOption["series"] = [];
  if (layers.envelope) {
    series.push(
      {
        name: "envelope-base",
        type: "line",
        data: envelopeBase,
        stack: "envelope",
        stackStrategy: "all",
        connectNulls: false,
        symbol: "none",
        lineStyle: { opacity: 0 },
        silent: true,
        tooltip: { show: false },
      },
      {
        name: "envelope-span",
        type: "line",
        data: envelopeSpan,
        stack: "envelope",
        stackStrategy: "all",
        connectNulls: false,
        symbol: "none",
        lineStyle: { opacity: 0 },
        areaStyle: { color: "rgba(34,211,238,0.12)" },
        silent: true,
        tooltip: { show: false },
      },
    );
  }
  if (layers.sigma) {
    series.push(
      {
        name: "sigma-base",
        type: "line",
        data: sigmaBase,
        stack: "sigma",
        stackStrategy: "all",
        connectNulls: false,
        symbol: "none",
        lineStyle: { opacity: 0 },
        silent: true,
        tooltip: { show: false },
      },
      {
        name: "sigma-span",
        type: "line",
        data: sigmaSpan,
        stack: "sigma",
        stackStrategy: "all",
        connectNulls: false,
        symbol: "none",
        lineStyle: { opacity: 0 },
        areaStyle: { color: "rgba(34,211,238,0.22)" },
        silent: true,
        tooltip: { show: false },
      },
    );
  }
  series.push({
    name: "quality-bands",
    type: "line",
    xAxisIndex: 1,
    data: [],
    silent: true,
    symbol: "none",
    tooltip: { show: false },
    markArea: {
      silent: true,
      itemStyle: { color: "rgba(150,160,176,0.16)" },
      data:
        slots.length > 0
          ? runs.map(([startIdx, endIdx]) => [
              { xAxis: startIdx - 0.5 },
              { xAxis: endIdx + 0.5 },
            ])
          : [],
    },
  });
  if (layers.limits) {
    series.push({
      name: "limit-lines",
      type: "line",
      xAxisIndex: 0,
      data: [],
      silent: true,
      symbol: "none",
      tooltip: { show: false },
      markLine: {
        symbol: "none",
        data: markLines,
      },
    });
  }
  if (layers.avg) {
    const markPointData: {
      name: string;
      coord: [string, number];
      symbolSize: number;
      itemStyle: { color: string; borderColor: string; borderWidth: number; shadowBlur: number; shadowColor: string };
      label: { show: boolean; formatter: string; color: string; fontSize: number };
    }[] = [];
    if (minAt && summaryMin != null) {
      markPointData.push({
        name: "min",
        coord: [slotForInstant(minAt, intervalMs), summaryMin],
        symbolSize: focusedSlot === slotForInstant(minAt, intervalMs) ? 11 : 8,
        itemStyle: {
          color: "#22D3EE",
          borderColor: "#E6EAF0",
          borderWidth: 1,
          shadowBlur: 6,
          shadowColor: "rgba(34,211,238,0.45)",
        },
        label: { show: true, formatter: "MIN", color: "#96A0B0", fontSize: 10 },
      });
    }
    if (maxAt && summaryMax != null) {
      markPointData.push({
        name: "max",
        coord: [slotForInstant(maxAt, intervalMs), summaryMax],
        symbolSize: focusedSlot === slotForInstant(maxAt, intervalMs) ? 11 : 8,
        itemStyle: {
          color: "#22D3EE",
          borderColor: "#E6EAF0",
          borderWidth: 1,
          shadowBlur: 6,
          shadowColor: "rgba(34,211,238,0.45)",
        },
        label: { show: true, formatter: "MAX", color: "#96A0B0", fontSize: 10 },
      });
    }
    series.push({
      name: "avg",
      type: "line",
      data: avgData,
      connectNulls: false,
      symbol: "circle",
      symbolSize: 4,
      lineStyle: { width: 2, color: "#22D3EE" },
      itemStyle: { color: "#22D3EE" },
      markPoint: markPointData.length ? { data: markPointData } : undefined,
    });
  }

  return {
    backgroundColor: "transparent",
    animation: false,
    grid: { left: 48, right: 16, top: 24, bottom: 28, containLabel: true },
    tooltip: {
      trigger: "axis",
      backgroundColor: "#121418",
      borderColor: "#262B33",
      textStyle: { color: "#E6EAF0", fontFamily: "JetBrains Mono, monospace", fontSize: 12 },
      formatter: (params) => {
        const items = Array.isArray(params) ? params : [params];
        const idx = items[0]?.dataIndex;
        if (typeof idx !== "number") return "";
        const bucket = bucketRows[idx];
        const slot = slots[idx];
        if (!slot) return "";
        const t = new Date(slot).toLocaleTimeString("en-IN", { hour12: false });
        if (!bucket) return `${t}<br/>—`;
        const parts = [
          t,
          `Max ${bucket.max ?? "—"} ${unit}`,
          `Avg ${bucket.avg ?? "—"} ${unit}`,
          `Min ${bucket.min ?? "—"} ${unit}`,
          `σ ${bucket.stdDev ?? "—"}`,
          `n ${bucket.sampleCount}`,
        ];
        if (bucket.badQualityCount > 0) parts.push(`degraded ${bucket.badQualityCount}`);
        return parts.join("<br/>");
      },
    },
    xAxis: [
      {
        type: "category",
        boundaryGap: true,
        data: slots,
        axisLabel: {
          hideOverlap: true,
          color: "#96A0B0",
          fontSize: 11,
          formatter: (value: string) => formatCategoryAxisTick(value, longSpan),
        },
      },
      {
        type: "value",
        min: -0.5,
        max: Math.max(0.5, slots.length - 0.5),
        show: false,
      },
    ],
    yAxis: {
      type: "value",
      scale: true,
      min: yMin,
      max: yMax,
      axisLabel: { color: "#96A0B0", fontSize: 11 },
    },
    brush: { xAxisIndex: 0, brushType: "lineX", toolbox: [] },
    series,
  };
}