"use client";

import { Badge } from "@/components/ui/badge";
import {
  bufferBarTone,
  edgeHealthConfigTooltip,
  edgeHealthStatusLabel,
} from "@/lib/edgeHealth";
import { formatRelativeAgeMs } from "@/lib/format";
import { useEffectiveAgeMs } from "@/hooks/useEffectiveAgeMs";
import type { EdgeHealthState, EdgeHealthStatus } from "@/lib/types";
import { cn } from "@/lib/utils";

const STATUS_VARIANT: Record<
  EdgeHealthStatus,
  "emerald" | "slate" | "amber" | "rose"
> = {
  ONLINE: "emerald",
  IDLE: "slate",
  BACKOFF: "amber",
  SECURITY_REJECTED: "rose",
  OFFLINE: "rose",
  UNKNOWN: "slate",
};

const STATUS_GLOW: Record<EdgeHealthStatus, string> = {
  ONLINE: "glow-green",
  IDLE: "",
  BACKOFF: "glow-amber",
  SECURITY_REJECTED: "glow-red",
  OFFLINE: "glow-red",
  UNKNOWN: "",
};

const BUFFER_FILL: Record<ReturnType<typeof bufferBarTone>, string> = {
  emerald: "bg-emerald-500",
  amber: "bg-amber-400",
  rose: "bg-rose-500",
};

function HeartbeatAge({
  heartbeatAgeMs,
}: {
  heartbeatAgeMs: number | null;
}) {
  const age = useEffectiveAgeMs(null, heartbeatAgeMs);
  const label = formatRelativeAgeMs(age);
  if (!label) {
    return null;
  }
  return (
    <span className="mono font-mono text-xs tabular-nums text-slate-400">
      Heartbeat {label}
    </span>
  );
}

function BufferUtilizationBar({ edgeHealth }: { edgeHealth: EdgeHealthState }) {
  const percent = edgeHealth.bufferUtilizationPercent ?? 0;
  const tone = bufferBarTone(percent);
  const width = Math.min(100, Math.max(0, percent));
  return (
    <div className="flex min-w-[10rem] flex-1 items-center gap-2">
      <div
        className="h-1.5 flex-1 overflow-hidden rounded-full bg-slate-800"
        role="progressbar"
        aria-valuenow={width}
        aria-valuemin={0}
        aria-valuemax={100}
      >
        <div
          className={cn("h-full rounded-full transition-[width]", BUFFER_FILL[tone])}
          style={{ width: `${width}%` }}
        />
      </div>
      <span className="mono shrink-0 font-mono text-xs tabular-nums text-slate-400">
        {edgeHealth.bufferMaxCapacity != null
          ? `${edgeHealth.bufferedMessagesCount}/${edgeHealth.bufferMaxCapacity}`
          : edgeHealth.bufferedMessagesCount}
        {edgeHealth.bufferUtilizationPercent != null
          ? ` (${edgeHealth.bufferUtilizationPercent}%)`
          : ""}
      </span>
    </div>
  );
}

export function EdgeHealthBanner({
  edgeHealth,
}: {
  edgeHealth: EdgeHealthState | null;
}) {
  if (!edgeHealth) {
    return (
      <div className="rounded-lg border border-slate-800 bg-slate-900 px-4 py-3 text-sm text-slate-400">
        Loading edge health…
      </div>
    );
  }

  const { status } = edgeHealth;
  const label = edgeHealthStatusLabel(status);
  const configTitle = edgeHealthConfigTooltip(edgeHealth);

  return (
    <div className="flex flex-col gap-2 rounded-lg border border-slate-800 bg-slate-900 px-4 py-3 text-sm">
      <div className="flex flex-wrap items-center gap-3">
        <Badge
          variant={STATUS_VARIANT[status]}
          className={cn("font-medium", STATUS_GLOW[status])}
        >
          {label}
        </Badge>
        {edgeHealth.phase ? (
          <span className="text-xs text-slate-500">
            Phase{" "}
            <span className="mono font-mono tabular-nums text-slate-300">
              {edgeHealth.phase}
            </span>
          </span>
        ) : null}
        <span className="ml-auto">
          <HeartbeatAge heartbeatAgeMs={edgeHealth.heartbeatAgeMs} />
        </span>
      </div>
      <div className="flex flex-wrap items-center gap-3">
        <BufferUtilizationBar edgeHealth={edgeHealth} />
        {edgeHealth.appliedVersion != null ? (
          <Badge variant="slate" className="text-xs font-normal" title={configTitle}>
            Config v{edgeHealth.appliedVersion}
          </Badge>
        ) : null}
        {edgeHealth.bufferDroppedCount > 0 ? (
          <Badge
            variant="rose"
            className={cn("font-medium font-mono tabular-nums glow-red")}
            title={
              edgeHealth.bufferLastDroppedAt
                ? `Last drop ${edgeHealth.bufferLastDroppedAt}`
                : undefined
            }
          >
            Dropped {edgeHealth.bufferDroppedCount}
          </Badge>
        ) : null}
      </div>
    </div>
  );
}