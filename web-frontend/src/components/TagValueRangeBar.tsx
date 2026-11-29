"use client";

import { cn } from "@/lib/utils";

type Props = {
  value: unknown;
  minValue: number | null;
  maxValue: number | null;
  warningLow: number | null;
  warningHigh: number | null;
  criticalLow: number | null;
  criticalHigh: number | null;
};

function pctAlong(value: number, min: number, max: number): number {
  if (max <= min) {
    return 50;
  }
  return Math.min(100, Math.max(0, ((value - min) / (max - min)) * 100));
}

function bandLeft(p: number): string {
  return `${p}%`;
}

export function TagValueRangeBar({
  value,
  minValue,
  maxValue,
  warningLow,
  warningHigh,
  criticalLow,
  criticalHigh,
}: Props) {
  if (typeof value !== "number" || !Number.isFinite(value)) {
    return null;
  }
  if (minValue == null || maxValue == null || !Number.isFinite(minValue) || !Number.isFinite(maxValue)) {
    return null;
  }
  if (maxValue <= minValue) {
    return null;
  }

  const fill = pctAlong(value, minValue, maxValue);
  const bands: { left: number; width: number; className: string }[] = [];

  const addBand = (low: number | null, high: number | null, className: string) => {
    if (low == null || high == null) {
      return;
    }
    const l = pctAlong(low, minValue, maxValue);
    const h = pctAlong(high, minValue, maxValue);
    bands.push({ left: l, width: Math.max(0, h - l), className });
  };

  addBand(criticalLow, warningLow, "bg-rose-500/25");
  addBand(warningLow, warningHigh, "bg-amber-500/20");
  addBand(warningHigh, criticalHigh, "bg-rose-500/25");

  return (
    <div className="relative mt-1 h-1 w-full min-w-[5rem] max-w-[8rem] overflow-hidden rounded-full bg-slate-800">
      {bands.map((band, i) => (
        <span
          key={i}
          className={cn("absolute inset-y-0", band.className)}
          style={{ left: bandLeft(band.left), width: `${band.width}%` }}
        />
      ))}
      <span
        className="absolute inset-y-0 w-0.5 bg-cyan-400 shadow-[0_0_4px_rgba(34,211,238,0.6)]"
        style={{ left: `calc(${fill}% - 1px)` }}
      />
    </div>
  );
}