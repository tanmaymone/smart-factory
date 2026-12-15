"use client";

import { startTransition, useEffect, useState } from "react";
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
import { fetchTelemetryHistoryStats } from "@/lib/telemetryHistoryStatsApi";
import type { TrendIntervalToken, TrendStatsPayload } from "@/lib/trendInterval";
import {
  datetimeLocalToIso,
  defaultTrendFromIso,
  defaultTrendToIso,
  formatTrendWindowSubtitle,
  isoToDatetimeLocal,
} from "@/lib/trendWindow";
import type { TelemetryRow } from "@/lib/types";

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
  const [stats, setStats] = useState<TrendStatsPayload | null>(null);
  const [fromIso, setFromIso] = useState(() => defaultTrendFromIso(6));
  const [toIso, setToIso] = useState(() => defaultTrendToIso());
  const [fromLocal, setFromLocal] = useState(() => isoToDatetimeLocal(defaultTrendFromIso(6)));
  const [toLocal, setToLocal] = useState(() => isoToDatetimeLocal(defaultTrendToIso()));
  const [interval, setInterval] = useState<TrendIntervalToken>("1m");

  useEffect(() => {
    if (!open || !row) {
      startTransition(() => {
        setStatus("idle");
        setMessage(null);
        setStats(null);
      });
      return;
    }
    const from = datetimeLocalToIso(fromLocal) || fromIso;
    const to = datetimeLocalToIso(toLocal) || toIso;
    if (!from || !to || new Date(from).getTime() >= new Date(to).getTime()) {
      startTransition(() => {
        setStatus("error");
        setMessage("From must be before to.");
        setStats(null);
      });
      return;
    }
    const controller = new AbortController();
    startTransition(() => {
      setStatus("loading");
      setMessage(null);
    });
    void fetchTelemetryHistoryStats(
      { siteId, lineId, tagCode: row.tagCode, from, to, interval },
      controller.signal,
    ).then((result) => {
      if (result.ok) {
        setFromIso(from);
        setToIso(to);
        setStats(result.stats);
        const empty = result.stats.sampleCount === 0 || result.stats.buckets.length < 2;
        setStatus(empty ? "error" : "ok");
        setMessage(empty ? "No numeric history in this window." : null);
      } else {
        setStats(null);
        setStatus("error");
        setMessage(result.message);
      }
    });
    return () => controller.abort();
  }, [open, row, siteId, lineId, fromLocal, toLocal, interval]);

  const unit = row?.unit ?? "";

  return (
    <Dialog open={open} onOpenChange={onOpenChange}>
      <DialogContent className="fixed right-0 top-0 h-full max-h-full w-[min(100%,28rem)] translate-x-0 translate-y-0 rounded-none border-l border-border">
        <DialogHeader>
          <DialogTitle className="font-mono tabular-nums">
            {row?.tagCode ?? "Tag trend"}
          </DialogTitle>
          <DialogDescription>{formatTrendWindowSubtitle(fromIso, toIso)}</DialogDescription>
        </DialogHeader>
        <ParameterTrendWindowControls
          fromLocal={fromLocal}
          toLocal={toLocal}
          interval={interval}
          onFrom={setFromLocal}
          onTo={setToLocal}
          onInterval={setInterval}
        />
        {status === "loading" ? (
          <p className="text-sm text-muted-foreground">Loading trend…</p>
        ) : null}
        {status === "error" && message ? (
          <p className="text-sm text-amber-400">{message}</p>
        ) : null}
        {status === "ok" && stats ? (
          <div className="flex flex-col gap-4">
            <ParameterTrendSummary stats={stats} unit={unit} />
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