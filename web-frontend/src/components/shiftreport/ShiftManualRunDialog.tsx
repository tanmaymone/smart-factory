"use client";

import { useEffect, useRef, useState } from "react";
import { useShiftReportConsole } from "@/components/shiftreport/ShiftReportContext";
import { Button } from "@/components/ui/button";
import {
  Dialog,
  DialogContent,
  DialogHeader,
  DialogTitle,
} from "@/components/ui/dialog";
import { Input } from "@/components/ui/input";
import { LabelWithInfo } from "@/components/help/LabelWithInfo";
import { Label } from "@/components/ui/label";
import { StatusLedBadge } from "@/components/ui/status-led-badge";
import { dryRunShiftReport, runShiftReport, ShiftReportApiError } from "@/lib/shiftReportApi";
import type { ShiftReportRunResponse, ShiftReportTriggerRequest } from "@/lib/shiftReportTypes";
import { deliveryOutcomeTone, runStatusTone } from "@/lib/shiftReportStatus";
import {
  formatWindowInSiteZone,
  isValidIanaTimezone,
  siteLocalDateTimeToIso,
} from "@/lib/shiftReportTime";

export function ShiftManualRunDialog() {
  const ctx = useShiftReportConsole();
  const snapshot = ctx.manualRunSnapshot;
  const open = ctx.manualRunOpen && snapshot != null;
  const [customStart, setCustomStart] = useState("");
  const [customEnd, setCustomEnd] = useState("");
  const [boundError, setBoundError] = useState<string | null>(null);
  const [inFlight, setInFlight] = useState(false);
  const [result, setResult] = useState<ShiftReportRunResponse | null>(null);
  const [preview, setPreview] = useState<string | null>(null);
  const [scopeStale, setScopeStale] = useState(false);
  const inFlightRef = useRef(false);

  useEffect(() => {
    if (!open) {
      setCustomStart("");
      setCustomEnd("");
      setBoundError(null);
      setResult(null);
      setPreview(null);
      setScopeStale(false);
    }
  }, [open]);

  const tz = snapshot?.siteTimezone ?? "";
  const tzOk = tz !== "" && isValidIanaTimezone(tz);
  const mutationsDisabled = ctx.mutationsDisabled;

  const buildTrigger = (): ShiftReportTriggerRequest | null => {
    const hasStart = Boolean(customStart.trim());
    const hasEnd = Boolean(customEnd.trim());
    if (hasStart !== hasEnd) {
      setBoundError("Provide both custom window bounds or leave both empty.");
      return null;
    }
    if (!hasStart && !hasEnd) return {};
    if (!tzOk) {
      setBoundError("Site timezone is invalid; cannot parse custom bounds.");
      return null;
    }
    const startIso = siteLocalDateTimeToIso(customStart, tz);
    const endIso = siteLocalDateTimeToIso(customEnd, tz);
    if (!startIso || !endIso) {
      setBoundError("Could not parse custom bounds in site timezone.");
      return null;
    }
    if (Date.parse(endIso) <= Date.parse(startIso)) {
      setBoundError("Window end must be after start.");
      return null;
    }
    setBoundError(null);
    return { shiftWindowStart: startIso, shiftWindowEnd: endIso };
  };

  const settleScopeCheck = () => {
    if (snapshot && ctx.scopeKey !== snapshot.scopeKey) {
      setScopeStale(true);
    }
  };

  const onPreview = async () => {
    if (!snapshot || mutationsDisabled || inFlightRef.current) return;
    const body = buildTrigger();
    if (body === null) return;
    inFlightRef.current = true;
    setInFlight(true);
    const startGen = ctx.scopeGenRef.current;
    try {
      const res = await dryRunShiftReport(snapshot.schedule.id, body);
      if (ctx.scopeGenRef.current !== startGen) {
        settleScopeCheck();
        return;
      }
      const fmt = formatWindowInSiteZone(
        res.shiftWindowStart,
        res.shiftWindowEnd,
        snapshot.siteTimezone,
      );
      setPreview(`Preview ${fmt.label} · AI ${res.aiStatus}`);
    } catch (err) {
      ctx.handleApiError(err);
    } finally {
      inFlightRef.current = false;
      setInFlight(false);
    }
  };

  const onRun = async () => {
    if (!snapshot || mutationsDisabled || inFlightRef.current) return;
    const body = buildTrigger();
    if (body === null) return;
    inFlightRef.current = true;
    setInFlight(true);
    setResult(null);
    try {
      const res = await runShiftReport(snapshot.schedule.id, body);
      const stale = ctx.scopeKey !== snapshot.scopeKey;
      setScopeStale(stale);
      setResult(res);
    } catch (err) {
      if (err instanceof ShiftReportApiError) {
        if (err.status === 503 && err.body.code === "SHIFT_REPORTS_DISABLED") {
          ctx.setMutationsDisabled(true);
          ctx.setBanner(err.body.message);
        } else {
          ctx.setBanner(`${err.body.code}: ${err.body.message}`);
        }
      } else {
        ctx.handleApiError(err);
      }
    } finally {
      inFlightRef.current = false;
      setInFlight(false);
    }
  };

  const onOpenChange = (next: boolean) => {
    if (inFlightRef.current) return;
    ctx.setManualRunOpen(next);
    if (!next) {
      ctx.setManualRunSnapshot(null);
    }
  };

  const actionsDisabled = mutationsDisabled || inFlight || scopeStale;

  return (
    <Dialog open={open} onOpenChange={onOpenChange}>
      <DialogContent
        className="max-w-lg"
        onEscapeKeyDown={(e) => (inFlight ? e.preventDefault() : undefined)}
        onPointerDownOutside={(e) => (inFlight ? e.preventDefault() : undefined)}
      >
        <DialogHeader>
          <DialogTitle>Manual shift run</DialogTitle>
        </DialogHeader>
        {snapshot ? (
          <div className="flex flex-col gap-3 text-sm">
            <p className="text-muted-foreground">{snapshot.schedule.name}</p>
            {scopeStale ? (
              <p className="text-amber-300" role="status">
                Site or line scope changed during this run. Close to continue in the current
                scope.
              </p>
            ) : null}
            <div className="grid gap-2 sm:grid-cols-2">
              <div>
                <LabelWithInfo termId="shift.manual-window" htmlFor="sr-win-start">
                  Custom start (site local)
                </LabelWithInfo>
                <Input
                  id="sr-win-start"
                  type="datetime-local"
                  disabled={!tzOk || actionsDisabled}
                  value={customStart}
                  onChange={(e) => setCustomStart(e.target.value)}
                />
              </div>
              <div>
                <LabelWithInfo termId="shift.manual-window" htmlFor="sr-win-end">
                  Custom end (site local)
                </LabelWithInfo>
                <Input
                  id="sr-win-end"
                  type="datetime-local"
                  disabled={!tzOk || actionsDisabled}
                  value={customEnd}
                  onChange={(e) => setCustomEnd(e.target.value)}
                />
              </div>
            </div>
            {boundError ? <p className="text-xs text-rose-400">{boundError}</p> : null}
            {preview ? <p className="text-cyan-400">{preview}</p> : null}
            {result ? (
              <div className="flex flex-col gap-2 border-t border-border pt-3">
                <StatusLedBadge tone={runStatusTone(result.status)}>{result.status}</StatusLedBadge>
                <p className="text-xs text-muted-foreground">
                  {
                    formatWindowInSiteZone(
                      result.shiftWindowStart,
                      result.shiftWindowEnd,
                      snapshot.siteTimezone,
                    ).label
                  }
                </p>
                <ul className="flex flex-col gap-1">
                  {result.deliveries.map((d) => (
                    <li key={d.id} className="flex items-center gap-2 font-mono text-xs">
                      <StatusLedBadge tone={deliveryOutcomeTone(d.outcome)}>
                        {d.outcome}
                      </StatusLedBadge>
                      {d.recipientEmail}
                      {d.detail ? <span className="text-muted-foreground">{d.detail}</span> : null}
                    </li>
                  ))}
                </ul>
                {result.aiSummary?.executiveSummary ? (
                  <p className="text-sm text-muted-foreground">{result.aiSummary.executiveSummary}</p>
                ) : null}
              </div>
            ) : null}
            <div className="flex flex-wrap gap-2">
              {!scopeStale ? (
                <>
                  <Button
                    type="button"
                    variant="secondary"
                    disabled={actionsDisabled}
                    aria-busy={inFlight}
                    onClick={() => void onPreview()}
                  >
                    Preview
                  </Button>
                  <Button
                    type="button"
                    disabled={actionsDisabled}
                    aria-busy={inFlight}
                    onClick={() => void onRun()}
                  >
                    Run now
                  </Button>
                </>
              ) : null}
              <Button
                type="button"
                variant="ghost"
                disabled={inFlight && !scopeStale}
                onClick={() => onOpenChange(false)}
              >
                Close
              </Button>
            </div>
          </div>
        ) : null}
      </DialogContent>
    </Dialog>
  );
}