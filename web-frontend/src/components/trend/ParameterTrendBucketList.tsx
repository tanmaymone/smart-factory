"use client";

import { formatTimestamp, formatValue } from "@/lib/format";
import type { TrendStatsBucket } from "@/lib/trendInterval";

export function ParameterTrendBucketList({
  buckets,
  unit,
}: {
  buckets: TrendStatsBucket[];
  unit: string;
}) {
  const rows = [...buckets].reverse();
  return (
    <ul className="max-h-[40vh] space-y-1 overflow-y-auto text-sm">
      {rows.map((bucket) => (
        <li
          key={bucket.time}
          className="grid grid-cols-[1fr_auto] gap-x-2 gap-y-0.5 font-mono tabular-nums slashed-zero text-secondary-foreground"
        >
          <span className="col-span-2 text-muted-foreground">{formatTimestamp(bucket.time)}</span>
          <span className="text-xs text-muted-foreground">max</span>
          <span className="text-cyan-400 text-right">{formatValue(bucket.max, unit)}</span>
          <span className="text-xs text-muted-foreground">avg</span>
          <span className="text-cyan-400 text-right">{formatValue(bucket.avg, unit)}</span>
          <span className="text-xs text-muted-foreground">σ</span>
          <span className="text-cyan-400 text-right">{formatValue(bucket.stdDev, unit)}</span>
        </li>
      ))}
    </ul>
  );
}