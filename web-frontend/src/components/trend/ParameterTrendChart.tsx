"use client";

import { useMemo } from "react";
import type { TrendStatsBucket } from "@/lib/trendInterval";

export function ParameterTrendChart({ buckets }: { buckets: TrendStatsBucket[] }) {
  const model = useMemo(() => {
    const numeric = buckets.filter((b) => b.avg != null && Number.isFinite(b.avg));
    if (numeric.length < 2) {
      return null;
    }
    const w = 280;
    const h = 80;
    const highs: number[] = [];
    const lows: number[] = [];
    const avgs: number[] = [];
    const maxs: number[] = [];
    for (const b of numeric) {
      const avg = b.avg as number;
      avgs.push(avg);
      maxs.push(b.max ?? avg);
      const spread = b.stdDev != null && Number.isFinite(b.stdDev) ? b.stdDev : 0;
      highs.push(avg + spread);
      lows.push(avg - spread);
    }
    const minY = Math.min(...lows, ...maxs);
    const maxY = Math.max(...highs, ...maxs);
    const span = maxY - minY || 1;
    const step = w / (numeric.length - 1);
    const yAt = (v: number) => h - ((v - minY) / span) * (h - 4) - 2;
    const toPoints = (values: number[]) =>
      values.map((v, i) => `${i * step},${yAt(v)}`).join(" ");
    const bandUpper = highs.map((v, i) => `${i * step},${yAt(v)}`);
    const bandLower = [...lows].reverse().map((v, idx) => {
      const i = lows.length - 1 - idx;
      return `${i * step},${yAt(v)}`;
    });
    return {
      w,
      h,
      avgLine: toPoints(avgs),
      maxLine: toPoints(maxs),
      band: [...bandUpper, ...bandLower].join(" "),
    };
  }, [buckets]);

  if (!model) {
    return (
      <p className="text-sm text-muted-foreground">Not enough numeric points for a trend.</p>
    );
  }

  return (
    <svg
      viewBox={`0 0 ${model.w} ${model.h}`}
      className="w-full text-cyan-400"
      role="img"
      aria-label="Parameter trend with average, max, and standard deviation band"
    >
      <polygon points={model.band} className="fill-cyan-400/15 stroke-none" />
      <polyline
        fill="none"
        stroke="currentColor"
        strokeWidth="0.75"
        strokeOpacity={0.55}
        points={model.maxLine}
      />
      <polyline fill="none" stroke="currentColor" strokeWidth="1.5" points={model.avgLine} />
    </svg>
  );
}