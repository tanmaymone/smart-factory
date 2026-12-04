import type { QuantileBandDto } from "@/lib/batchAiTypes";
import type { RecipeRuleExecutionLogResponse } from "@/lib/recipeTypes";

export type ChartMetric = "VALUE" | "D1" | "D2";

export type ChartPoint = { tMs: number; y: number };

export type ChartScale = {
  minY: number;
  maxY: number;
  minT: number;
  maxT: number;
  width: number;
  height: number;
};

export function metricUsesTelemetryHistory(metric: ChartMetric): boolean {
  return metric === "VALUE";
}

export function bandFromEnvelope(
  band: QuantileBandDto | null | undefined,
): { p10: number | null; p50: number | null; p90: number | null } {
  if (!band) {
    return { p10: null, p50: null, p90: null };
  }
  return { p10: band.p10, p50: band.p50, p90: band.p90 };
}

export function computeChartScale(
  points: ChartPoint[],
  bands: { p10: number | null; p90: number | null }[],
  width: number,
  height: number,
  padding = 8,
): ChartScale {
  const ys: number[] = [];
  for (const p of points) ys.push(p.y);
  for (const b of bands) {
    if (b.p10 != null) ys.push(b.p10);
    if (b.p90 != null) ys.push(b.p90);
  }
  const ts = points.map((p) => p.tMs);
  const minY = ys.length ? Math.min(...ys) : 0;
  const maxY = ys.length ? Math.max(...ys) : 1;
  const minT = ts.length ? Math.min(...ts) : 0;
  const maxT = ts.length ? Math.max(...ts) : 1;
  const spanY = maxY - minY || 1;
  const spanT = maxT - minT || 1;
  return {
    minY: minY - spanY * 0.05,
    maxY: maxY + spanY * 0.05,
    minT,
    maxT: minT + spanT,
    width: width - padding * 2,
    height: height - padding * 2,
  };
}

export function xForTime(scale: ChartScale, tMs: number, padding = 8): number {
  const span = scale.maxT - scale.minT || 1;
  return padding + ((tMs - scale.minT) / span) * scale.width;
}

export function yForValue(scale: ChartScale, y: number, padding = 8): number {
  const span = scale.maxY - scale.minY || 1;
  return padding + scale.height - ((y - scale.minY) / span) * scale.height;
}

export function polylinePoints(points: ChartPoint[], scale: ChartScale, padding = 8): string {
  return points
    .map((p) => `${xForTime(scale, p.tMs, padding)},${yForValue(scale, p.y, padding)}`)
    .join(" ");
}

export type RuleMarkerKind =
  | "SHADOW_MATCHED"
  | "ALERT_EMITTED"
  | "PROPOSAL_CREATED"
  | "AUTO_DISPATCHED"
  | "BLOCKED";

export function classifyRuleMarker(outcome: string): RuleMarkerKind {
  if (outcome.startsWith("BLOCKED")) return "BLOCKED";
  if (outcome === "SHADOW_MATCHED") return "SHADOW_MATCHED";
  if (outcome === "ALERT_EMITTED") return "ALERT_EMITTED";
  if (outcome === "PROPOSAL_CREATED" || outcome === "DOWNGRADED_TO_PROPOSAL") {
    return "PROPOSAL_CREATED";
  }
  if (outcome === "AUTO_DISPATCHED") return "AUTO_DISPATCHED";
  return "SHADOW_MATCHED";
}

export function ruleMarkersFromLogs(
  logs: RecipeRuleExecutionLogResponse[],
): { tMs: number; kind: RuleMarkerKind; ruleKey: string | null }[] {
  return logs.map((log) => ({
    tMs: Date.parse(log.triggeredAt),
    kind: classifyRuleMarker(log.outcome),
    ruleKey: log.ruleKey,
  }));
}

export function mergeSignalRingBuffer(
  existing: ChartPoint[],
  updates: ChartPoint[],
  maxPoints = 240,
): ChartPoint[] {
  const merged = [...existing, ...updates].sort((a, b) => a.tMs - b.tMs);
  if (merged.length <= maxPoints) return merged;
  return merged.slice(merged.length - maxPoints);
}