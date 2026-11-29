import { Badge } from "@/components/ui/badge";
import { deriveTelemetryFeedState, feedStateLabel, type FeedState } from "@/lib/telemetryDisplay";
import type { EdgeHealthState, RegistryLifecycle, TelemetryRow } from "@/lib/types";

const VARIANT: Record<FeedState, "slate" | "emerald" | "amber" | "rose"> = {
  pendingActivation: "slate",
  idle: "slate",
  noDataYet: "slate",
  live: "emerald",
  stale: "amber",
  edgeOffline: "rose",
  uncertain: "amber",
  bad: "rose",
};

export function TelemetryQualityBadge({
  row,
  siteLifecycle,
  lineLifecycle,
  edgeHealth,
}: {
  row: TelemetryRow;
  siteLifecycle?: RegistryLifecycle;
  lineLifecycle?: RegistryLifecycle;
  edgeHealth?: EdgeHealthState | null;
}) {
  const state = deriveTelemetryFeedState({
    siteLifecycle,
    lineLifecycle,
    tagLifecycle: row.lifecycle,
    hasSample: row.hasSample,
    quality: row.quality,
    stale: row.stale,
    staleReason: row.staleReason,
    edgeHealth,
  });
  const showOpcQuality =
  (state === "stale" || state === "edgeOffline") && row.quality != null;
  return (
    <div className="flex flex-col gap-0.5">
      <Badge variant={VARIANT[state]}>{feedStateLabel(state)}</Badge>
      {showOpcQuality ? (
        <span className="mono font-mono text-[10px] tabular-nums uppercase tracking-wide text-slate-500">
          OPC {row.quality}
        </span>
      ) : null}
    </div>
  );
}