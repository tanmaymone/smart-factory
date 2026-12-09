"use client";

import { useEffect, useRef, useState } from "react";
import { EdgeHealthBanner } from "@/components/EdgeHealthBanner";
import { StatusLedBadge } from "@/components/ui/status-led-badge";
import { TagAgeCell } from "@/components/TagAgeCell";
import { matchesBatchEventScope } from "@/lib/batchEventScope";
import { mergeSignalUpdates } from "@/lib/batchLiveSignalMerge";
import type { BatchStreamEvent } from "@/lib/batchStreamTypes";
import { fetchBatchLiveSignals } from "@/lib/recipeApi";
import { signalStabilityLabel } from "@/lib/recipePlainLanguage";
import type { TagLiveSignalDto } from "@/lib/recipeTypes";
import { subscribeTelemetryStream } from "@/lib/telemetryStreamHub";
import type { EdgeHealthState } from "@/lib/types";

function signalTone(status: TagLiveSignalDto["status"]): "good" | "warn" | "idle" {
  if (status === "VALID") return "good";
  if (status === "WARMING_UP" || status === "STALE" || status === "REPLAY") return "warn";
  return "idle";
}

export function LiveSignalStrip({
  siteId,
  lineId,
  batchId,
  generation,
  edgeHealth,
  onUnknownTag,
}: {
  siteId: string;
  lineId: string;
  batchId: string;
  generation: number;
  edgeHealth: EdgeHealthState | null;
  onUnknownTag?: () => void;
}) {
  const [signals, setSignals] = useState<TagLiveSignalDto[]>([]);
  const genRef = useRef(generation);
  genRef.current = generation;

  useEffect(() => {
    const controller = new AbortController();
    void fetchBatchLiveSignals(batchId, controller.signal)
      .then((res) => setSignals(res.signals))
      .catch(() => setSignals([]));
    return () => controller.abort();
  }, [batchId, generation]);

  useEffect(() => {
    return subscribeTelemetryStream({
      onBatchEvent: (event: BatchStreamEvent) => {
        if (!matchesBatchEventScope(event, siteId, lineId, batchId)) return;
        if (event.eventType !== "SIGNAL_UPDATE") return;
        setSignals((prev) => {
          const known = new Set(prev.map((s) => s.tagCode));
          const unknown = event.signals.some((s) => !known.has(s.tagCode));
          if (unknown) onUnknownTag?.();
          return mergeSignalUpdates(prev, event.signals, event.capturedAt);
        });
      },
    });
  }, [siteId, lineId, batchId, onUnknownTag]);

  return (
    <section className="rounded-lg border border-border bg-card p-4" data-testid="live-signal-strip">
      <h3 className="mb-2 text-sm font-medium">Live signals</h3>
      <EdgeHealthBanner edgeHealth={edgeHealth} />
      <ul className="mt-2 space-y-2">
        {(signals ?? []).map((s) => (
          <li
            key={s.tagCode}
            className="flex flex-wrap items-center justify-between gap-2 border-t border-border pt-2 text-sm"
          >
            <span className="font-mono text-cyan-400">{s.tagCode}</span>
            <StatusLedBadge tone={signalTone(s.status)} data-testid={`signal-${s.tagCode}`}>
              {signalStabilityLabel(s.valid, s.r2)}
            </StatusLedBadge>
            <span className="font-mono tabular-nums text-compact text-cyan-400">
              {s.filteredValue ?? "—"}
              {s.unit ? ` ${s.unit}` : ""}
            </span>
            <span className="text-muted-foreground text-compact">
              {s.status === "REPLAY" ? "Old buffered data ignored" : s.status}
              {s.status === "REPLAY" ? ` · ${s.replayCount}` : ""}
            </span>
            <span className="text-muted-foreground text-compact">
              n={s.sampleCount}/{s.minSamplesRequired} · {s.windowSec}s
            </span>
            <TagAgeCell timestamp={s.lastSampleAt} />
          </li>
        ))}
      </ul>
    </section>
  );
}