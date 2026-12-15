export const TREND_INTERVAL_OPTIONS = [
  { value: "1m", label: "1 min" },
  { value: "5m", label: "5 min" },
  { value: "15m", label: "15 min" },
  { value: "1h", label: "1 hour" },
  { value: "6h", label: "6 hours" },
  { value: "1d", label: "1 day" },
] as const;

export type TrendIntervalToken = (typeof TREND_INTERVAL_OPTIONS)[number]["value"];

export type TrendStatsBucket = {
  time: string;
  sampleCount: number;
  max: number | null;
  avg: number | null;
  stdDev: number | null;
};

export type TrendStatsPayload = {
  from: string;
  to: string;
  interval: string;
  sampleCount: number;
  max: number | null;
  avg: number | null;
  stdDev: number | null;
  buckets: TrendStatsBucket[];
};