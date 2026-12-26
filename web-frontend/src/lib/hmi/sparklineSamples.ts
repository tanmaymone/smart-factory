import type { HmiElement } from "@/lib/hmiTypes";
import type { TelemetryRow } from "@/lib/types";
import type { SparklineSample } from "@/lib/telemetryHistoryApi";

export const SPARKLINE_BUFFER_CAP = 120;

export function sparklineTagWindows(elements: HmiElement[]): Map<string, number> {
  const windows = new Map<string, number>();
  for (const el of elements) {
    if (el.type !== "MINI_SPARKLINE") continue;
    const prev = windows.get(el.tagCode) ?? 0;
    windows.set(el.tagCode, Math.max(prev, el.windowSec));
  }
  return windows;
}

export function appendSparklineSample(
  list: SparklineSample[],
  sample: SparklineSample,
  cap = SPARKLINE_BUFFER_CAP,
): SparklineSample[] {
  const last = list[list.length - 1];
  if (last && last.t === sample.t && last.v === sample.v) return list;
  return [...list, sample].slice(-cap);
}

export function sampleTimeFromTelemetryRow(row: TelemetryRow): number {
  if (row.timestamp) {
    const parsed = Date.parse(row.timestamp);
    if (Number.isFinite(parsed)) return parsed;
  }
  return Date.now();
}

export function filterSparklineWindow(
  samples: SparklineSample[],
  windowSec: number,
  now = Date.now(),
): SparklineSample[] {
  const maxAge = windowSec * 1000;
  return samples
    .filter((s) => now - s.t <= maxAge)
    .sort((a, b) => a.t - b.t);
}

export function sparklinePolylinePoints(
  samples: SparklineSample[],
  width: number,
  height: number,
): string | null {
  if (samples.length < 2) return null;
  const min = Math.min(...samples.map((s) => s.v));
  const max = Math.max(...samples.map((s) => s.v));
  const valueSpan = max - min || 1;
  const t0 = samples[0]!.t;
  const t1 = samples[samples.length - 1]!.t;
  const timeSpan = Math.max(t1 - t0, 1);
  return samples
    .map((s) => {
      const x = ((s.t - t0) / timeSpan) * width;
      const y = height - ((s.v - min) / valueSpan) * height;
      return `${x},${y}`;
    })
    .join(" ");
}