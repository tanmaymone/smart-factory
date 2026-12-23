"use client";

import { useEffect, useState } from "react";
import { useShiftReportConsole } from "@/components/shiftreport/ShiftReportContext";
import {
  Dialog,
  DialogContent,
  DialogHeader,
  DialogTitle,
} from "@/components/ui/dialog";
import { StatusLedBadge } from "@/components/ui/status-led-badge";
import { getShiftRun } from "@/lib/shiftReportApi";
import type { ShiftReportRunResponse } from "@/lib/shiftReportTypes";
import { deliveryOutcomeTone, runStatusTone } from "@/lib/shiftReportStatus";
import { formatInstantInSiteZone, formatWindowInSiteZone } from "@/lib/shiftReportTime";

export function ShiftRunDetailDialog() {
  const ctx = useShiftReportConsole();
  const open = Boolean(ctx.runDetailId);
  const [run, setRun] = useState<ShiftReportRunResponse | null>(null);
  const [loading, setLoading] = useState(false);

  useEffect(() => {
    if (!ctx.runDetailId) {
      setRun(null);
      return;
    }
    const ac = new AbortController();
    const gen = ctx.scopeGenRef.current;
    setLoading(true);
    void getShiftRun(ctx.runDetailId, ac.signal)
      .then((row) => {
        if (gen === ctx.scopeGenRef.current) setRun(row);
      })
      .catch((err) => {
        if (!ac.signal.aborted) ctx.handleApiError(err);
      })
      .finally(() => {
        if (gen === ctx.scopeGenRef.current) setLoading(false);
      });
    return () => ac.abort();
  }, [ctx.runDetailId, ctx.scopeGenRef, ctx.scopeKey, ctx.handleApiError]);

  const matched = run
    ? ctx.schedules.find((s) => s.id === run.scheduleId)
    : null;
  const tz = matched?.timezone || ctx.siteTimezone;
  const window =
    run != null
      ? formatWindowInSiteZone(run.shiftWindowStart, run.shiftWindowEnd, tz)
      : null;

  return (
    <Dialog open={open} onOpenChange={(next) => !next && ctx.setRunDetailId(null)}>
      <DialogContent className="max-w-2xl">
        <DialogHeader>
          <DialogTitle>Run detail</DialogTitle>
        </DialogHeader>
        {loading ? <p className="text-sm text-muted-foreground">Loading…</p> : null}
        {run && window ? (
          <div className="flex max-h-[70vh] flex-col gap-3 overflow-y-auto text-sm">
            <StatusLedBadge tone={runStatusTone(run.status)}>{run.status}</StatusLedBadge>
            <p className="font-mono text-xs text-cyan-400">{window.label}</p>
            <p className="text-xs text-muted-foreground">{window.caption}</p>
            <div>
              <p className="font-medium">Deliveries</p>
              <ul className="mt-1 flex flex-col gap-2">
                {run.deliveries.map((d) => (
                  <li key={d.id} className="rounded border border-border px-2 py-1 font-mono text-xs">
                    <StatusLedBadge tone={deliveryOutcomeTone(d.outcome)}>
                      {d.outcome}
                    </StatusLedBadge>{" "}
                    {d.recipientEmail}
                    <span className="text-muted-foreground">
                      {" "}
                      · {formatInstantInSiteZone(d.attemptedAt, tz).label}
                    </span>
                    {d.detail ? (
                      <p className="mt-1 text-muted-foreground">{d.detail}</p>
                    ) : null}
                  </li>
                ))}
              </ul>
            </div>
            {run.aiSummary ? (
              <div>
                <p className="font-medium">AI summary</p>
                <p className="text-muted-foreground">{run.aiSummary.executiveSummary}</p>
                {run.aiSummary.disclaimer ? (
                  <p className="text-xs text-muted-foreground">{run.aiSummary.disclaimer}</p>
                ) : null}
              </div>
            ) : null}
            {run.snapshot ? (
              <p className="text-xs text-muted-foreground">
                Telemetry tags: {run.snapshot.telemetry.tags.length} · Commands:{" "}
                {run.snapshot.commands.total}
                {run.snapshot.recipes.length > 0
                  ? ` · Recipes: ${run.snapshot.recipes.length}`
                  : ""}
              </p>
            ) : null}
          </div>
        ) : null}
      </DialogContent>
    </Dialog>
  );
}