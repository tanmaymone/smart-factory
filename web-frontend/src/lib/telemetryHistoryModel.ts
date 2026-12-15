import type { TelemetryHistoryPoint } from "@/lib/telemetryHistoryApi";
import type { TelemetryStatsBucket, TelemetryStatsPayload, TrendIntervalToken } from "@/lib/trendInterval";
import { intervalToMs, TREND_INTERVAL_OPTIONS } from "@/lib/trendInterval";
import type { TelemetryRow } from "@/lib/types";

export const slotMsForInstant = (iso: string, intervalMs: number): number =>
  Math.floor(Date.parse(iso) / intervalMs) * intervalMs;

export const slotForInstant = (iso: string, intervalMs: number): string =>
  new Date(slotMsForInstant(iso, intervalMs)).toISOString();

/** UTC window for one 60s bucket starting at a 1m slot instant. */
export function minuteWindowFromSlot(slotIso: string): { from: string; to: string } {
  const fromMs = Date.parse(slotIso);
  if (!Number.isFinite(fromMs)) {
    return { from: slotIso, to: slotIso };
  }
  return {
    from: new Date(fromMs).toISOString(),
    to: new Date(fromMs + 60_000).toISOString(),
  };
}

export function displayUnit(unit: string): string {
  const norm = unit.trim().toLowerCase();
  if (["celcius", "celsius", "centigrade", "degc", "deg c", "°c"].includes(norm)) {
    return "°C";
  }
  return unit;
}

export type HeaderPill = { label: string; tone: "ok" | "warn" | "crit" | "degraded" };

export function resolveHeaderPill(
  row: Pick<TelemetryRow, "severity" | "quality" | "stale">,
): HeaderPill {
  if (row.severity === "CRITICAL") return { label: "CRIT", tone: "crit" };
  if (row.severity === "WARNING") return { label: "WARN", tone: "warn" };
  if (row.quality === "BAD") return { label: "BAD", tone: "degraded" };
  if (row.quality === "UNCERTAIN") return { label: "UNCERTAIN", tone: "degraded" };
  if (row.stale) return { label: "STALE", tone: "degraded" };
  if (row.quality !== "GOOD") return { label: "NO DATA", tone: "degraded" };
  return { label: "OK", tone: "ok" };
}

export type TrendPreset = "15m" | "1h" | "6h" | "24h" | "7d";

export function presetWindow(preset: TrendPreset, nowMs = Date.now()): {
  from: string;
  to: string;
  interval: TrendIntervalToken;
} {
  const to = new Date(nowMs).toISOString();
  const spans: Record<TrendPreset, { ms: number; interval: TrendIntervalToken }> = {
    "15m": { ms: 15 * 60_000, interval: "1m" },
    "1h": { ms: 60 * 60_000, interval: "1m" },
    "6h": { ms: 6 * 60 * 60_000, interval: "1m" },
    "24h": { ms: 24 * 60 * 60_000, interval: "5m" },
    "7d": { ms: 7 * 24 * 60 * 60_000, interval: "15m" },
  };
  const span = spans[preset];
  const from = new Date(nowMs - span.ms).toISOString();
  return { from, to, interval: span.interval };
}

export function resolveBrushWindow(
  coordRange: [number, number],
  slots: string[],
  mode: { kind: "buckets"; intervalMs: number } | { kind: "raw" },
): { from: string; to: string } | null {
  if (slots.length === 0) return null;
  const lo = Math.max(0, Math.min(slots.length - 1, Math.floor(Math.min(coordRange[0], coordRange[1]))));
  const hi = Math.max(0, Math.min(slots.length - 1, Math.ceil(Math.max(coordRange[0], coordRange[1]))));
  const fromMs = Date.parse(slots[lo]!);
  const toMs =
    mode.kind === "buckets" ? Date.parse(slots[hi]!) + mode.intervalMs : Date.parse(slots[hi]!);
  if (!Number.isFinite(fromMs) || !Number.isFinite(toMs) || fromMs >= toMs) return null;
  return { from: new Date(fromMs).toISOString(), to: new Date(toMs).toISOString() };
}

/** Keep the chosen bucket unless it would exceed the 1000-bucket query cap. */
export function coarsenIntervalForSpan(
  current: TrendIntervalToken,
  spanMs: number,
): TrendIntervalToken {
  if (!Number.isFinite(spanMs) || spanMs <= 0) return current;
  if (Math.ceil(spanMs / intervalToMs(current)) <= 1000) return current;
  const fit = pickFinerInterval(spanMs);
  return fit === "raw" ? "1m" : fit;
}

export function pickFinerInterval(spanMs: number): TrendIntervalToken | "raw" {
  if (spanMs <= 60_000) return "raw";
  for (const opt of TREND_INTERVAL_OPTIONS) {
    const intervalMs = intervalToMs(opt.value);
    const buckets = Math.ceil(spanMs / intervalMs);
    if (buckets <= 1000) return opt.value;
  }
  return "1d";
}

export function rawPointsToBuckets(points: TelemetryHistoryPoint[]): TelemetryStatsBucket[] {
  const out: TelemetryStatsBucket[] = [];
  for (const point of points) {
    const isDegraded = point.quality === "BAD" || point.quality === "UNCERTAIN";
    if (point.numericValue !== null && Number.isFinite(point.numericValue)) {
      out.push({
        time: point.time,
        sampleCount: 1,
        min: point.numericValue,
        max: point.numericValue,
        avg: point.numericValue,
        stdDev: null,
        badQualityCount: isDegraded ? 1 : 0,
      });
    } else if (isDegraded && point.booleanValue == null && point.stringValue == null) {
      out.push({
        time: point.time,
        sampleCount: 0,
        min: null,
        max: null,
        avg: null,
        stdDev: null,
        badQualityCount: 1,
      });
    }
  }
  return out;
}

export function buildBucketGrid(
  from: string,
  to: string,
  intervalMs: number,
  buckets: TelemetryStatsBucket[],
): { slots: string[]; rows: (TelemetryStatsBucket | null)[] } {
  const fromMs = slotMsForInstant(from, intervalMs);
  const toMs = Date.parse(to);
  const bucketBySlotMs = new Map<number, TelemetryStatsBucket>();
  for (const bucket of buckets) {
    const ms = Date.parse(bucket.time);
    if (Number.isFinite(ms)) bucketBySlotMs.set(slotMsForInstant(bucket.time, intervalMs), bucket);
  }
  const slots: string[] = [];
  const rows: (TelemetryStatsBucket | null)[] = [];
  for (let t = fromMs; t < toMs; t += intervalMs) {
    const slotIso = new Date(t).toISOString();
    slots.push(slotIso);
    rows.push(bucketBySlotMs.get(t) ?? null);
  }
  return { slots, rows };
}

export function isTelemetryAnomaly(
  bucket: TelemetryStatsBucket,
  summary: Pick<TelemetryStatsPayload, "avg" | "stdDev">,
  bounds: Pick<
    TelemetryRow,
    "warningLow" | "warningHigh" | "criticalLow" | "criticalHigh" | "minValue" | "maxValue"
  >,
): boolean {
  if (bucket.badQualityCount > 0) return true;
  if (bucket.max !== null && Number.isFinite(bucket.max)) {
    if (
      (bounds.warningHigh != null && bucket.max >= bounds.warningHigh) ||
      (bounds.criticalHigh != null && bucket.max >= bounds.criticalHigh) ||
      (bounds.maxValue != null && bucket.max > bounds.maxValue)
    ) {
      return true;
    }
  }
  if (bucket.min !== null && Number.isFinite(bucket.min)) {
    if (
      (bounds.warningLow != null && bucket.min <= bounds.warningLow) ||
      (bounds.criticalLow != null && bucket.min <= bounds.criticalLow) ||
      (bounds.minValue != null && bucket.min < bounds.minValue)
    ) {
      return true;
    }
  }
  if (
    summary.stdDev !== null &&
    Number.isFinite(summary.stdDev) &&
    summary.stdDev > 0 &&
    summary.avg !== null &&
    Number.isFinite(summary.avg) &&
    bucket.avg !== null &&
    Number.isFinite(bucket.avg) &&
    Math.abs(bucket.avg - summary.avg) > 2 * summary.stdDev
  ) {
    return true;
  }
  return false;
}

export function cvPercent(avg: number | null, stdDev: number | null): string {
  if (avg == null || stdDev == null || !Number.isFinite(avg) || !Number.isFinite(stdDev) || avg === 0) {
    return "—";
  }
  return `${((stdDev / Math.abs(avg)) * 100).toFixed(1)}%`;
}

function neutralizeFormula(value: string): string {
  if (value.length === 0) return value;
  const first = value.charAt(0);
  if (first === "=" || first === "+" || first === "-" || first === "@" || first === "\t" || first === "\r") {
    return `'${value}`;
  }
  return value;
}

function csvCell(raw: string, sanitize: boolean): string {
  const value = sanitize ? neutralizeFormula(raw) : raw;
  if (value.includes(",") || value.includes('"') || value.includes("\n") || value.includes("\r")) {
    return `"${value.replace(/"/g, '""')}"`;
  }
  return value;
}

export function toTelemetryCsv(rows: TelemetryStatsBucket[]): string {
  const header = "time,min,avg,max,stdDev,sampleCount,badQualityCount";
  const lines = rows.map((r) => {
    const nums = [
      r.time,
      r.min != null ? String(r.min) : "",
      r.avg != null ? String(r.avg) : "",
      r.max != null ? String(r.max) : "",
      r.stdDev != null ? String(r.stdDev) : "",
      String(r.sampleCount),
      String(r.badQualityCount),
    ];
    return nums
      .map((cell, i) => (i === 0 ? csvCell(cell, true) : cell))
      .join(",");
  });
  return `\uFEFF${header}\n${lines.join("\n")}\n`;
}

export function isEmptyBucketWindow(stats: TelemetryStatsPayload): boolean {
  return stats.sampleCount === 0 && stats.badQualityCount === 0 && stats.buckets.length === 0;
}