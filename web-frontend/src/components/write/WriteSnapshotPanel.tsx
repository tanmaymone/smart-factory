"use client";

import { InfoDisclosure } from "@/components/help/InfoDisclosure";
import { formatValue } from "@/lib/format";
import type { TelemetryRow } from "@/lib/types";
import { cn } from "@/lib/utils";

export type WriteSnapshot = {
  value: unknown;
  quality: string | null;
  minValue: number | null;
  maxValue: number | null;
  unit: string;
};

export function WriteSnapshotPanel({
  snapshot,
  liveDrift,
}: {
  snapshot: WriteSnapshot | null;
  liveDrift: TelemetryRow | null;
}) {
  const boundsLabel =
    snapshot?.minValue != null || snapshot?.maxValue != null
      ? `${snapshot?.minValue ?? "—"} … ${snapshot?.maxValue ?? "—"}`
      : "unbounded";

  return (
    <div className="rounded-md border border-border bg-background/50 px-3 py-2">
      <p className="flex items-center gap-1 text-compact uppercase tracking-wide text-muted-foreground">
        Snapshot at open
        <InfoDisclosure
          termIds={["write.snapshot", "write.bounds"]}
          className="h-6 w-6"
        />
      </p>
      <p className="mono font-mono tabular-nums text-foreground">
        {formatValue(snapshot?.value, snapshot?.unit ?? "") || "—"}
        {" · quality "}
        {snapshot?.quality ?? "—"}
      </p>
      <p className="mono font-mono tabular-nums text-muted-foreground">Bounds {boundsLabel}</p>
      {liveDrift ? (
        <p
          className={cn(
            "mt-1 mono font-mono tabular-nums",
            liveDrift.quality === "BAD" || liveDrift.quality === "UNCERTAIN"
              ? "text-amber-400"
              : "text-secondary-foreground",
          )}
        >
          Live now {formatValue(liveDrift.value, liveDrift.unit) || "—"} ·{" "}
          {liveDrift.quality ?? "—"}
        </p>
      ) : null}
    </div>
  );
}
