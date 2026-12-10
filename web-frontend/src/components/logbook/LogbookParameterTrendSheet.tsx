"use client";

import { useEffect, useMemo, useState } from "react";
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogHeader,
  DialogTitle,
} from "@/components/ui/dialog";
import { fetchReadingSeries } from "@/lib/logbookApi";
import type { MonitorEquipmentItem, MonitorParameterLatest } from "@/lib/logbookTypes";
import { formatTimestamp } from "@/lib/format";

function Sparkline({ values }: { values: number[] }) {
  const path = useMemo(() => {
    if (values.length < 2) return null;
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
    return { points: coords.join(" "), w, h, min, max };
  }, [values]);

  if (!path) {
    return <p className="text-sm text-muted-foreground">Not enough numeric points for a trend.</p>;
  }

  return (
    <svg viewBox={`0 0 ${path.w} ${path.h}`} className="w-full text-cyan-400" role="img">
      <polyline fill="none" stroke="currentColor" strokeWidth="1.5" points={path.points} />
    </svg>
  );
}

export function LogbookParameterTrendSheet({
  open,
  onOpenChange,
  equipment,
  parameter,
  from,
  to,
}: {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  equipment: MonitorEquipmentItem | null;
  parameter: MonitorParameterLatest | null;
  from: string;
  to: string;
}) {
  const [status, setStatus] = useState<"idle" | "loading" | "ok" | "error">("idle");
  const [points, setPoints] = useState<{ t: string; v: number }[]>([]);

  useEffect(() => {
    if (!open || !equipment || !parameter || parameter.unregistered || !parameter.parameterId) {
      setStatus("idle");
      setPoints([]);
      return;
    }
    const controller = new AbortController();
    setStatus("loading");
    const parameterId = parameter.parameterId;
    void fetchReadingSeries(
      {
        qrToken: equipment.qrToken,
        parameterId,
        from,
        to,
        limit: 500,
      },
      controller.signal,
    )
      .then((series) => {
        setPoints(series.points.map((p) => ({ t: p.recordedAt, v: p.valueNumeric })));
        setStatus(series.points.length === 0 ? "error" : "ok");
      })
      .catch(() => setStatus("error"));
    return () => controller.abort();
  }, [open, equipment, parameter, from, to]);

  const spark = points.map((p) => p.v);
  const recent = [...points].reverse().slice(0, 12);

  return (
    <Dialog open={open} onOpenChange={onOpenChange}>
      <DialogContent className="fixed right-0 top-0 h-full max-h-full w-[min(100%,28rem)] translate-x-0 translate-y-0 rounded-none border-l border-border">
        <DialogHeader>
          <DialogTitle className="font-display text-lg">
            {parameter?.parameterName ?? "Parameter trend"}
          </DialogTitle>
          <DialogDescription>
            {equipment?.businessId ?? ""} · GET /api/logbook/readings/series
          </DialogDescription>
        </DialogHeader>
        {status === "loading" ? <p className="text-sm text-muted-foreground">Loading series…</p> : null}
        {status === "error" ? (
          <p className="text-sm text-amber-400">No numeric points in this window.</p>
        ) : null}
        {status === "ok" ? (
          <div className="flex flex-col gap-4">
            <div className="rounded-md border border-border bg-background/60 p-3">
              <Sparkline values={spark} />
            </div>
            <p className="text-xs text-muted-foreground">
              Bounds {parameter?.minValue ?? "—"} – {parameter?.maxValue ?? "—"} {parameter?.unit ?? ""}
            </p>
            <ul className="max-h-[50vh] space-y-1 overflow-y-auto text-sm">
              {recent.map((point) => (
                <li key={point.t} className="flex justify-between gap-2 font-mono tabular-nums slashed-zero">
                  <span className="text-muted-foreground">{formatTimestamp(point.t)}</span>
                  <span className="text-cyan-400">{point.v}</span>
                </li>
              ))}
            </ul>
          </div>
        ) : null}
      </DialogContent>
    </Dialog>
  );
}