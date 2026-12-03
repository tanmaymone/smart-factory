"use client";

import { StatusLedBadge } from "@/components/ui/status-led-badge";
import type { LinkedTelemetryView } from "@/lib/logbookTypes";
import {
  evaluateClientDiscrepancy,
  formatStaleReasonLabel,
} from "@/lib/logbookDiscrepancy";

export function RoundLinkedTelemetryHint({
  live,
  unit,
  manualValueText,
}: {
  live: LinkedTelemetryView;
  unit: string | null;
  manualValueText: string;
}) {
  const liveDisplay =
    live.liveValue == null && live.liveNumericValue == null
      ? "No live data yet"
      : String(live.liveValue ?? live.liveNumericValue);
  const client = evaluateClientDiscrepancy(manualValueText, live.discrepancyDelta, live);
  const showDiscrepancy = client.discrepancyFlag;
  const staleLabel = formatStaleReasonLabel(live.staleReason);

  return (
    <div className="mt-1 flex flex-col gap-1 rounded-md border border-border/80 bg-background/60 px-2 py-1.5 text-xs">
      <div className="flex flex-wrap items-center gap-2 text-muted-foreground">
        <span className="font-mono text-compact">{live.tagCode}</span>
        <span className="font-mono text-cyan-400 tabular-nums slashed-zero">
          {liveDisplay}
          {unit && liveDisplay !== "No live data yet" ? ` ${unit}` : ""}
        </span>
        {live.liveQuality ? (
          <StatusLedBadge tone={live.liveQuality.toUpperCase() === "GOOD" ? "good" : "warn"}>
            {live.liveQuality}
          </StatusLedBadge>
        ) : null}
        {live.stale ? (
          <StatusLedBadge tone="warn">{staleLabel ?? "STALE"}</StatusLedBadge>
        ) : live.ageMs != null ? (
          <span className="text-muted-foreground">{Math.round(live.ageMs / 1000)}s ago</span>
        ) : null}
      </div>
      {showDiscrepancy ? (
        <span className="text-amber-400">Manual value differs from live by more than allowed delta.</span>
      ) : null}
    </div>
  );
}