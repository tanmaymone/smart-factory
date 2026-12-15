import type { ReadingSeriesResponse } from "@/lib/logbookTypes";
import type { TrendStatsPayload } from "@/lib/trendInterval";

export function trendStatsFromReadingSeries(
  from: string,
  to: string,
  series: ReadingSeriesResponse,
): TrendStatsPayload | null {
  if (!series.interval || !series.summary || !series.buckets) {
    return null;
  }
  return {
    from,
    to,
    interval: series.interval,
    sampleCount: series.summary.sampleCount,
    max: series.summary.max,
    avg: series.summary.avg,
    stdDev: series.summary.stdDev,
    buckets: series.buckets,
  };
}