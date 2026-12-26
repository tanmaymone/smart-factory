"use client";

import { useMemo } from "react";
import { formatValue } from "@/lib/format";
import {
  buildBucketGrid,
  isTelemetryAnomaly,
  minuteWindowFromSlot,
  rawPointsToBuckets,
  slotForInstant,
} from "@/lib/telemetryHistoryModel";
import type { HistoryView } from "@/lib/telemetryHistoryTypes";
import type { TelemetryStatsBucket, TelemetryStatsPayload } from "@/lib/trendInterval";
import { intervalToMs } from "@/lib/trendInterval";
import type { TelemetryRow } from "@/lib/types";
import {
  Table,
  TableBody,
  TableCell,
  TableHead,
  TableHeader,
  TableRow,
} from "@/components/ui/table";

export function TelemetryHistoryTable({
  view,
  stats,
  unit,
  intervalMs,
  focusedSlot,
  anomaliesOnly,
  bounds,
  onRowClick,
  onInspectRawMinute,
  onRowHover,
  rowRefs,
}: {
  view: HistoryView;
  stats: TelemetryStatsPayload;
  unit: string;
  intervalMs: number;
  focusedSlot: string | null;
  anomaliesOnly: boolean;
  bounds: Pick<
    TelemetryRow,
    "warningLow" | "warningHigh" | "criticalLow" | "criticalHigh" | "minValue" | "maxValue"
  >;
  onRowClick: (slotIso: string) => void;
  onInspectRawMinute?: (window: { from: string; to: string }) => void;
  onRowHover: (categoryIndex: number | null) => void;
  rowRefs: React.MutableRefObject<Map<string, HTMLTableRowElement>>;
}) {
  const { rows, categorySlots } = useMemo(() => {
    let buckets: TelemetryStatsBucket[] = [];
    let slots: string[] = [];
    if (view.kind === "buckets") {
      const grid = buildBucketGrid(stats.from, stats.to, intervalMs, stats.buckets);
      slots = grid.slots;
      buckets = grid.rows.filter((b): b is TelemetryStatsBucket => b != null);
    } else {
      buckets = rawPointsToBuckets(view.points);
    }
    if (anomaliesOnly) {
      buckets = buckets.filter((b) => isTelemetryAnomaly(b, stats, bounds));
    }
    return { rows: [...buckets].reverse(), categorySlots: slots };
  }, [view, stats, intervalMs, anomaliesOnly, bounds]);

  const windowMin = stats.min;
  const windowMax = stats.max;
  const span =
    windowMin != null && windowMax != null && windowMax > windowMin ? windowMax - windowMin : null;

  const rawMode = view.kind === "raw";

  return (
    <div className="max-h-[36vh] min-w-0 overflow-auto overflow-x-auto rounded-md border border-border">
      <Table className="min-w-[40rem]">
        <TableHeader className="sticky top-0 z-10 bg-card">
          <TableRow>
            <TableHead>Time</TableHead>
            <TableHead className="text-right">Min</TableHead>
            <TableHead className="text-right">Avg</TableHead>
            <TableHead className="text-right">Max</TableHead>
            <TableHead>Range</TableHead>
            <TableHead className="text-right normal-case">σ</TableHead>
            <TableHead className="text-right">n</TableHead>
          </TableRow>
        </TableHeader>
        <TableBody>
          {rows.map((bucket) => {
            const rowSlot = slotForInstant(bucket.time, intervalMs);
            const isFocused = focusedSlot === rowSlot;
            return (
              <TableRow
                key={bucket.time}
                ref={(el) => {
                  if (el) rowRefs.current.set(rowSlot, el);
                  else rowRefs.current.delete(rowSlot);
                }}
                data-active={isFocused ? "true" : undefined}
                className={isFocused ? "bg-cyan-400/10" : undefined}
                onClick={() => onRowClick(rowSlot)}
                onDoubleClick={() => {
                  if (!onInspectRawMinute || rawMode || intervalMs !== 60_000) return;
                  onInspectRawMinute(minuteWindowFromSlot(rowSlot));
                }}
                title={!rawMode && intervalMs === 60_000 ? "Double-click to inspect raw samples for this minute" : undefined}
                onMouseEnter={() => {
                  const idx = categorySlots.indexOf(rowSlot);
                  onRowHover(idx >= 0 ? idx : null);
                }}
                onMouseLeave={() => onRowHover(null)}
              >
                <TableCell className="whitespace-nowrap font-mono text-xs tabular-nums">
                  {formatHistoryTableTime(bucket.time, rawMode)}
                </TableCell>
                <TableCell className="text-right font-mono text-sm tabular-nums text-cyan-400">
                  {formatValue(bucket.min, unit)}
                </TableCell>
                <TableCell className="text-right font-mono text-sm tabular-nums text-cyan-400">
                  {formatValue(bucket.avg, unit)}
                </TableCell>
                <TableCell className="text-right font-mono text-sm tabular-nums text-cyan-400">
                  {formatValue(bucket.max, unit)}
                </TableCell>
                <TableCell>
                  {span != null && bucket.min != null && bucket.max != null ? (
                    <RangeBar
                      left={(bucket.min - windowMin!) / span}
                      width={(bucket.max - bucket.min) / span}
                    />
                  ) : null}
                </TableCell>
                <TableCell className="text-right font-mono text-sm tabular-nums text-cyan-400">
                  {formatValue(bucket.stdDev, unit)}
                </TableCell>
                <TableCell className="text-right font-mono text-sm tabular-nums">
                  {bucket.sampleCount}
                </TableCell>
              </TableRow>
            );
          })}
        </TableBody>
      </Table>
    </div>
  );
}

function RangeBar({ left, width }: { left: number; width: number }) {
  const l = Math.max(0, Math.min(1, left)) * 100;
  const w = Math.max(2, Math.min(100 - l, width * 100));
  return (
    <div className="h-1.5 w-full max-w-[80px] rounded-sm bg-muted">
      <div className="h-full rounded-sm bg-cyan-500/70" style={{ marginLeft: `${l}%`, width: `${w}%` }} />
    </div>
  );
}

function formatHistoryTableTime(iso: string, rawMode: boolean): string {
  const ms = Date.parse(iso);
  if (!Number.isFinite(ms)) return iso;
  const d = new Date(ms);
  if (rawMode) {
    return new Intl.DateTimeFormat("en-IN", {
      timeZone: "Asia/Kolkata",
      hour: "2-digit",
      minute: "2-digit",
      second: "2-digit",
      hour12: false,
    }).format(d);
  }
  return new Intl.DateTimeFormat("en-IN", {
    timeZone: "Asia/Kolkata",
    day: "2-digit",
    month: "short",
    hour: "2-digit",
    minute: "2-digit",
    hour12: false,
  }).format(d);
}

export function scrollToFocusedSlot(
  rowRefs: React.MutableRefObject<Map<string, HTMLTableRowElement>>,
  slot: string | null,
) {
  if (!slot) return;
  rowRefs.current.get(slot)?.scrollIntoView({ block: "nearest", behavior: "smooth" });
}