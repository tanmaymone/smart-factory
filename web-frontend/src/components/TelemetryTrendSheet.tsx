"use client";

import { startTransition, useEffect, useMemo, useState } from "react";
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogHeader,
  DialogTitle,
} from "@/components/ui/dialog";
import {
  defaultHistoryFromIso,
  fetchTelemetryHistory,
  sparklineValues,
  type TelemetryHistoryPoint,
} from "@/lib/telemetryHistoryApi";
import { formatTimestamp, formatValue } from "@/lib/format";
import type { TelemetryRow } from "@/lib/types";

function Sparkline({ values }: { values: number[] }) {
  const path = useMemo(() => {
    if (values.length < 2) {
      return null;
    }
    const min = Math.min(...values);
    const max = Math.max(...values);
    const span = max - min || 1;
    const w = 280;
    const h = 64;
    const step = w / (values.length - 1);
    const coords = values.map((v, i) => {
      const x = i * step;
      const y = h - ((v - min) / span) * (h - 4) - 2;
      return `${x},${y}`;
    });
    return { points: coords.join(" "), w, h };
  }, [values]);

  if (!path) {
    return (
      <p className="text-sm text-muted-foreground">Not enough numeric points for a trend.</p>
    );
  }

  return (
    <svg
      viewBox={`0 0 ${path.w} ${path.h}`}
      className="w-full text-cyan-400"
      role="img"
      aria-label="Telemetry trend sparkline"
    >
      <polyline
        fill="none"
        stroke="currentColor"
        strokeWidth="1.5"
        points={path.points}
      />
    </svg>
  );
}

export function TelemetryTrendSheet({
  open,
  onOpenChange,
  siteId,
  lineId,
  row,
}: {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  siteId: string;
  lineId: string;
  row: TelemetryRow | null;
}) {
  const [status, setStatus] = useState<"idle" | "loading" | "ok" | "error">("idle");
  const [message, setMessage] = useState<string | null>(null);
  const [points, setPoints] = useState<TelemetryHistoryPoint[]>([]);

  useEffect(() => {
    if (!open || !row) {
      startTransition(() => {
        setStatus("idle");
        setMessage(null);
        setPoints([]);
      });
      return;
    }
    const controller = new AbortController();
    startTransition(() => {
      setStatus("loading");
      setMessage(null);
      setPoints([]);
    });
    void fetchTelemetryHistory(
      {
        siteId,
        lineId,
        tagCode: row.tagCode,
        from: defaultHistoryFromIso(6),
        limit: 300,
      },
      controller.signal,
    ).then((result) => {
      if (result.ok) {
        setPoints(result.points);
        setStatus(result.points.length === 0 ? "error" : "ok");
        setMessage(result.points.length === 0 ? "No history in the last 6 hours." : null);
      } else {
        setPoints([]);
        setStatus("error");
        setMessage(result.message);
      }
    });
    return () => controller.abort();
  }, [open, row, siteId, lineId]);

  const spark = sparklineValues(points);
  const recent = [...points].reverse().slice(0, 12);

  return (
    <Dialog open={open} onOpenChange={onOpenChange}>
      <DialogContent className="fixed right-0 top-0 h-full max-h-full w-[min(100%,28rem)] translate-x-0 translate-y-0 rounded-none border-l border-border">
        <DialogHeader>
          <DialogTitle className="font-mono tabular-nums">
            {row?.tagCode ?? "Tag trend"}
          </DialogTitle>
          <DialogDescription>
            Last 6 hours · GET /api/telemetry/history
          </DialogDescription>
        </DialogHeader>
        {status === "loading" ? (
          <p className="text-sm text-muted-foreground">Loading history…</p>
        ) : null}
        {status === "error" && message ? (
          <p className="text-sm text-amber-400">{message}</p>
        ) : null}
        {status === "ok" ? (
          <div className="flex flex-col gap-4">
            <div className="rounded-md border border-border bg-background/60 p-3">
              <Sparkline values={spark} />
            </div>
            <ul className="max-h-[50vh] space-y-1 overflow-y-auto text-sm">
              {recent.map((point) => (
                <li
                  key={point.time}
                  className="flex justify-between gap-2 font-mono tabular-nums text-secondary-foreground"
                >
                  <span className="text-muted-foreground">{formatTimestamp(point.time)}</span>
                  <span className="text-cyan-400">
                    {formatValue(
                      point.numericValue ?? point.booleanValue ?? point.stringValue,
                      row?.unit ?? "",
                    )}
                  </span>
                </li>
              ))}
            </ul>
          </div>
        ) : null}
      </DialogContent>
    </Dialog>
  );
}