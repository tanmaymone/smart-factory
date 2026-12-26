export const TREND_INTERVAL_OPTIONS = [
  { value: "1m", label: "1 min" },
  { value: "5m", label: "5 min" },
  { value: "15m", label: "15 min" },
  { value: "1h", label: "1 hour" },
  { value: "6h", label: "6 hours" },
  { value: "1d", label: "1 day" },
] as const;

export type TrendIntervalToken = (typeof TREND_INTERVAL_OPTIONS)[number]["value"];

/** Bucket interval plus raw history mode for telemetry drawer controls. */
export const TREND_INTERVAL_CONTROL_OPTIONS = [
  ...TREND_INTERVAL_OPTIONS,
  { value: "raw", label: "Raw (latest 1000)" },
] as const;

export type TrendIntervalControl = TrendIntervalToken | "raw";

export type TrendStatsBucket = {
  time: string;
  sampleCount: number;
  min?: number | null;
  max: number | null;
  avg: number | null;
  stdDev: number | null;
  badQualityCount?: number;
};

export type TrendStatsPayload = {
  from: string;
  to: string;
  interval: string;
  sampleCount: number;
  min?: number | null;
  minAt?: string | null;
  max: number | null;
  maxAt?: string | null;
  avg: number | null;
  stdDev: number | null;
  badQualityCount?: number;
  buckets: TrendStatsBucket[];
};

export type TelemetryStatsBucket = {
  time: string;
  sampleCount: number;
  min: number | null;
  max: number | null;
  avg: number | null;
  stdDev: number | null;
  badQualityCount: number;
};

export type TelemetryStatsPayload = {
  from: string;
  to: string;
  interval: TrendIntervalToken;
  sampleCount: number;
  min: number | null;
  minAt: string | null;
  max: number | null;
  maxAt: string | null;
  avg: number | null;
  stdDev: number | null;
  badQualityCount: number;
  buckets: TelemetryStatsBucket[];
};

export type ChartLayers = {
  avg: boolean;
  envelope: boolean;
  sigma: boolean;
  limits: boolean;
};

const INTERVAL_MS: Record<TrendIntervalToken, number> = {
  "1m": 60_000,
  "5m": 300_000,
  "15m": 900_000,
  "1h": 3_600_000,
  "6h": 21_600_000,
  "1d": 86_400_000,
};

export function intervalToMs(token: string): number {
  return INTERVAL_MS[token as TrendIntervalToken] ?? 60_000;
}