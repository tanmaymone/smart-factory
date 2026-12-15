"use client";

import { useEffect, useState } from "react";
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogHeader,
  DialogTitle,
} from "@/components/ui/dialog";
import { ParameterTrendBucketList } from "@/components/trend/ParameterTrendBucketList";
import { ParameterTrendChart } from "@/components/trend/ParameterTrendChart";
import { ParameterTrendSummary } from "@/components/trend/ParameterTrendSummary";
import { ParameterTrendWindowControls } from "@/components/trend/ParameterTrendWindowControls";
import { fetchReadingSeries } from "@/lib/logbookApi";
import { trendStatsFromReadingSeries } from "@/lib/logbookTrendStats";
import type { MonitorEquipmentItem, MonitorParameterLatest } from "@/lib/logbookTypes";
import type { TrendIntervalToken, TrendStatsPayload } from "@/lib/trendInterval";
import {
  datetimeLocalToIso,
  formatTrendWindowSubtitle,
  isoToDatetimeLocal,
} from "@/lib/trendWindow";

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
  const [stats, setStats] = useState<TrendStatsPayload | null>(null);
  const [fromLocal, setFromLocal] = useState(() => isoToDatetimeLocal(from));
  const [toLocal, setToLocal] = useState(() => isoToDatetimeLocal(to));
  const [interval, setInterval] = useState<TrendIntervalToken>("1h");
  const [windowIso, setWindowIso] = useState({ from, to });

  useEffect(() => {
    setFromLocal(isoToDatetimeLocal(from));
    setToLocal(isoToDatetimeLocal(to));
    setWindowIso({ from, to });
  }, [from, to]);

  useEffect(() => {
    if (!open || !equipment || !parameter || parameter.unregistered || !parameter.parameterId) {
      setStatus("idle");
      setStats(null);
      return;
    }
    const fromIso = datetimeLocalToIso(fromLocal) || windowIso.from;
    const toIso = datetimeLocalToIso(toLocal) || windowIso.to;
    if (!fromIso || !toIso || new Date(fromIso).getTime() >= new Date(toIso).getTime()) {
      setStatus("error");
      setStats(null);
      return;
    }
    const controller = new AbortController();
    setStatus("loading");
    const parameterId = parameter.parameterId;
    void fetchReadingSeries(
      {
        qrToken: equipment.qrToken,
        parameterId,
        from: fromIso,
        to: toIso,
        interval,
        limit: 500,
      },
      controller.signal,
    )
      .then((series) => {
        setWindowIso({ from: fromIso, to: toIso });
        const payload = trendStatsFromReadingSeries(fromIso, toIso, series);
        setStats(payload);
        const empty =
          !payload || payload.sampleCount === 0 || payload.buckets.length < 2;
        setStatus(empty ? "error" : "ok");
      })
      .catch(() => setStatus("error"));
    return () => controller.abort();
  }, [open, equipment, parameter, fromLocal, toLocal, windowIso.from, windowIso.to, interval]);

  const unit = parameter?.unit ?? "";

  return (
    <Dialog open={open} onOpenChange={onOpenChange}>
      <DialogContent className="fixed right-0 top-0 h-full max-h-full w-[min(100%,28rem)] translate-x-0 translate-y-0 rounded-none border-l border-border">
        <DialogHeader>
          <DialogTitle className="font-display text-lg">
            {parameter?.parameterName ?? "Parameter trend"}
          </DialogTitle>
          <DialogDescription>
            {equipment?.businessId ? `${equipment.businessId} · ` : ""}
            {formatTrendWindowSubtitle(windowIso.from, windowIso.to)}
          </DialogDescription>
        </DialogHeader>
        <ParameterTrendWindowControls
          fromLocal={fromLocal}
          toLocal={toLocal}
          interval={interval}
          onFrom={setFromLocal}
          onTo={setToLocal}
          onInterval={setInterval}
        />
        {status === "loading" ? <p className="text-sm text-muted-foreground">Loading trend…</p> : null}
        {status === "error" ? (
          <p className="text-sm text-amber-400">No numeric points in this window.</p>
        ) : null}
        {status === "ok" && stats ? (
          <div className="flex flex-col gap-4">
            <ParameterTrendSummary stats={stats} unit={unit} />
            <p className="text-xs text-muted-foreground">
              Bounds {parameter?.minValue ?? "—"} – {parameter?.maxValue ?? "—"} {unit}
            </p>
            <div className="rounded-md border border-border bg-background/60 p-3">
              <ParameterTrendChart buckets={stats.buckets} />
            </div>
            <ParameterTrendBucketList buckets={stats.buckets} unit={unit} />
          </div>
        ) : null}
      </DialogContent>
    </Dialog>
  );
}