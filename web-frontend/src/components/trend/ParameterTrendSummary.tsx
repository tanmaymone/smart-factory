"use client";

import { formatValue } from "@/lib/format";
import type { TrendStatsPayload } from "@/lib/trendInterval";

function fmtStat(value: number | null, unit: string): string {
  if (value == null || !Number.isFinite(value)) {
    return "—";
  }
  const text = formatValue(value, unit);
  return text || "—";
}

export function ParameterTrendSummary({
  stats,
  unit,
}: {
  stats: Pick<TrendStatsPayload, "sampleCount" | "max" | "avg" | "stdDev">;
  unit: string;
}) {
  return (
    <dl className="grid grid-cols-2 gap-2 text-sm sm:grid-cols-4">
      <div>
        <dt className="text-xs text-muted-foreground">Max</dt>
        <dd className="font-mono tabular-nums slashed-zero text-cyan-400">{fmtStat(stats.max, unit)}</dd>
      </div>
      <div>
        <dt className="text-xs text-muted-foreground">Avg</dt>
        <dd className="font-mono tabular-nums slashed-zero text-cyan-400">{fmtStat(stats.avg, unit)}</dd>
      </div>
      <div>
        <dt className="text-xs text-muted-foreground">Std dev</dt>
        <dd className="font-mono tabular-nums slashed-zero text-cyan-400">{fmtStat(stats.stdDev, unit)}</dd>
      </div>
      <div>
        <dt className="text-xs text-muted-foreground">Samples</dt>
        <dd className="font-mono tabular-nums slashed-zero text-secondary-foreground">{stats.sampleCount}</dd>
      </div>
    </dl>
  );
}