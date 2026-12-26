"use client";

import type { ReactNode } from "react";
import { formatValue } from "@/lib/format";
import { cvPercent, slotForInstant } from "@/lib/telemetryHistoryModel";
import type { TelemetryStatsPayload } from "@/lib/trendInterval";
import { intervalToMs, TREND_INTERVAL_CONTROL_OPTIONS, TREND_INTERVAL_OPTIONS } from "@/lib/trendInterval";
import { cn } from "@/lib/utils";

function timeHm(iso: string | null): string {
  if (!iso) return "";
  const ms = Date.parse(iso);
  if (!Number.isFinite(ms)) return "";
  return new Intl.DateTimeFormat("en-IN", {
    timeZone: "Asia/Kolkata",
    hour: "2-digit",
    minute: "2-digit",
    hour12: false,
  }).format(new Date(ms));
}

const cardShell =
  "flex min-h-[5.25rem] w-full flex-col gap-0.5 rounded-md border border-border bg-background/50 p-3 shadow-[inset_0_1px_0_0_rgba(255,255,255,0.04)]";
const focusShell =
  "cursor-pointer text-left font-sans transition-colors hover:border-border-emphasis hover:bg-accent/30 focus-visible:outline-none focus-visible:ring-1 focus-visible:ring-ring";

function KpiFootnote({ children }: { children: ReactNode }) {
  return <dd className="min-h-[1rem] text-xs leading-4 text-muted-foreground">{children}</dd>;
}

export function TelemetryHistoryKpis({
  stats,
  unit,
  rawMode,
  onFocusMin,
  onFocusMax,
}: {
  stats: TelemetryStatsPayload;
  unit: string;
  rawMode: boolean;
  onFocusMin: () => void;
  onFocusMax: () => void;
}) {
  const intervalLabel = rawMode
    ? (TREND_INTERVAL_CONTROL_OPTIONS.find((o) => o.value === "raw")?.label ?? "Raw")
    : (TREND_INTERVAL_OPTIONS.find((o) => o.value === stats.interval)?.label ?? stats.interval);

  return (
    <dl className="grid grid-cols-2 items-stretch gap-2.5 sm:grid-cols-5">
      <button type="button" className={cn(cardShell, focusShell, "m-0 border")} onClick={onFocusMin}>
        <dt className="text-xs font-medium text-muted-foreground">MIN</dt>
        <dd className="font-mono text-sm tabular-nums slashed-zero text-cyan-400">
          {formatValue(stats.min, unit) || "—"}
        </dd>
        <KpiFootnote>{timeHm(stats.minAt) ? `at ${timeHm(stats.minAt)}` : "\u00a0"}</KpiFootnote>
      </button>
      <div className={cardShell}>
        <dt className="text-xs font-medium text-muted-foreground">AVG</dt>
        <dd className="font-mono text-sm tabular-nums slashed-zero text-cyan-400">
          {formatValue(stats.avg, unit) || "—"}
        </dd>
        <KpiFootnote>CV {cvPercent(stats.avg, stats.stdDev)}</KpiFootnote>
      </div>
      <button type="button" className={cn(cardShell, focusShell, "m-0 border")} onClick={onFocusMax}>
        <dt className="text-xs font-medium text-muted-foreground">MAX</dt>
        <dd className="font-mono text-sm tabular-nums slashed-zero text-cyan-400">
          {formatValue(stats.max, unit) || "—"}
        </dd>
        <KpiFootnote>{timeHm(stats.maxAt) ? `at ${timeHm(stats.maxAt)}` : "\u00a0"}</KpiFootnote>
      </button>
      <div className={cardShell}>
        <dt className="text-xs font-medium text-muted-foreground">STD DEV</dt>
        <dd className="font-mono text-sm tabular-nums slashed-zero text-cyan-400">
          {formatValue(stats.stdDev, unit) || "—"}
        </dd>
        <KpiFootnote>{"\u00a0"}</KpiFootnote>
      </div>
      <div className={cn(cardShell, "col-span-2 sm:col-span-1")}>
        <dt className="text-xs font-medium text-muted-foreground">SAMPLES</dt>
        <dd className="font-mono text-sm tabular-nums slashed-zero text-secondary-foreground">
          {stats.sampleCount}
        </dd>
        <KpiFootnote>{intervalLabel}</KpiFootnote>
      </div>
    </dl>
  );
}

export function focusSlotForExtremum(
  stats: TelemetryStatsPayload,
  kind: "min" | "max",
): string | null {
  const iso = kind === "min" ? stats.minAt : stats.maxAt;
  if (!iso) return null;
  return slotForInstant(iso, intervalToMs(stats.interval));
}