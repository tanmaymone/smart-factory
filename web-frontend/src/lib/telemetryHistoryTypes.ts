import type { TelemetryHistoryPoint } from "@/lib/telemetryHistoryApi";
import type { TelemetryStatsBucket, TelemetryStatsPayload, TrendIntervalToken } from "@/lib/trendInterval";

export type HistoryView =
  | { kind: "buckets"; stats: TelemetryStatsPayload }
  | { kind: "raw"; from: string; to: string; points: TelemetryHistoryPoint[] };

export type TelemetryBounds = {
  warningLow: number | null;
  warningHigh: number | null;
  criticalLow: number | null;
  criticalHigh: number | null;
  minValue: number | null;
  maxValue: number | null;
};

export type { TelemetryStatsBucket, TelemetryStatsPayload, TrendIntervalToken };