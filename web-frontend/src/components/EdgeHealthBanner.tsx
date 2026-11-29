"use client";

import { useEffect, useRef, useState } from "react";
import { Badge } from "@/components/ui/badge";
import { edgeHealthStatusLabel } from "@/lib/edgeHealth";
import { formatRelativeAgeMs } from "@/lib/format";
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

function HeartbeatAge({
  heartbeatAgeMs,
}: {
  heartbeatAgeMs: number | null;
}) {
  const [tick, setTick] = useState(0);
  const anchorMs = useRef(Date.now());
  const anchorAge = useRef<number | null>(heartbeatAgeMs);

  useEffect(() => {
    anchorMs.current = Date.now();
    anchorAge.current = heartbeatAgeMs;
  }, [heartbeatAgeMs]);

  useEffect(() => {
    const id = setInterval(() => setTick((value) => value + 1), 1000);
    return () => clearInterval(id);
  }, []);

  void tick;
  if (anchorAge.current == null) {
    return null;
  }
  const age =
    anchorAge.current + Math.max(0, Date.now() - anchorMs.current);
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

  return (
    <div className="flex flex-wrap items-center gap-3 rounded-lg border border-slate-800 bg-slate-900 px-4 py-3 text-sm">
      <Badge
        variant={STATUS_VARIANT[status]}
        className={cn("font-medium", STATUS_GLOW[status])}
      >
        {label}
      </Badge>
      {edgeHealth.phase ? (
        <span className="text-slate-400">
          Phase{" "}
          <span className="mono font-mono tabular-nums text-slate-200">
            {edgeHealth.phase}
          </span>
        </span>
      ) : null}
      {edgeHealth.appliedVersion != null ? (
        <span className="text-slate-400">
          Config{" "}
          <span className="mono font-mono tabular-nums text-slate-200">
            v{edgeHealth.appliedVersion}
          </span>
        </span>
      ) : null}
      <span className="text-slate-400">
        Buffer{" "}
        <span
          className={cn(
            "mono font-mono tabular-nums",
            (edgeHealth.bufferUtilizationPercent ?? 0) >= 80
              ? "text-amber-400"
              : "text-slate-200",
          )}
        >
          {edgeHealth.bufferMaxCapacity != null
            ? `${edgeHealth.bufferedMessagesCount}/${edgeHealth.bufferMaxCapacity}`
            : edgeHealth.bufferedMessagesCount}
          {edgeHealth.bufferUtilizationPercent != null
            ? ` (${edgeHealth.bufferUtilizationPercent}%)`
            : ""}
        </span>
      </span>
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
      <HeartbeatAge heartbeatAgeMs={edgeHealth.heartbeatAgeMs} />
    </div>
  );
}