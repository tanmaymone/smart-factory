"use client";

import Link from "next/link";
import { CommandButtonWithInfo } from "@/components/help/CommandButtonWithInfo";
import { Button } from "@/components/ui/button";
import { StatusLedBadge, type StatusLedTone } from "@/components/ui/status-led-badge";
import { EvidenceReviewLine } from "@/components/logbook/EvidenceReviewLine";
import { LogbookUnregisteredBadge } from "@/components/logbook/LogbookUnregisteredBadge";
import type { MonitorEquipmentItem, MonitorParameterLatest } from "@/lib/logbookTypes";
import { formatStaleReasonLabel } from "@/lib/logbookDiscrepancy";

function statusTone(status: MonitorParameterLatest["status"]): StatusLedTone {
  if (status === "out_of_range") return "warn";
  if (status === "no_reading") return "idle";
  return "good";
}

export function LogbookMonitorEquipmentCard({
  equipment,
  onTrend,
  onRequestCorrection,
  canRequestCorrection,
}: {
  equipment: MonitorEquipmentItem;
  onTrend: (parameter: MonitorParameterLatest) => void;
  onRequestCorrection: (parameter: MonitorParameterLatest) => void;
  canRequestCorrection: boolean;
}) {
  return (
    <article className="rounded-md border border-border bg-card p-4">
      <header className="mb-3 flex flex-wrap items-center justify-between gap-2">
        <div>
          <h3 className="text-sm font-semibold font-display tracking-wide">{equipment.businessId}</h3>
          <p className="text-xs text-muted-foreground">
            {equipment.lineId}
            {equipment.areaName ? ` · ${equipment.areaName}` : ""}
          </p>
        </div>
      </header>
      <ul className="space-y-2">
        {equipment.parameters.map((param) => (
          <li
            key={param.parameterId ?? `adhoc:${param.parameterName}`}
            className="flex flex-wrap items-center justify-between gap-2 border-t border-border pt-2 first:border-t-0 first:pt-0"
          >
            <div className="min-w-0 flex-1">
              <div className="flex flex-wrap items-center gap-2">
                <span className="text-sm text-foreground">{param.parameterName}</span>
                {param.unregistered ? <LogbookUnregisteredBadge /> : null}
                <StatusLedBadge tone={statusTone(param.status)} className="text-compact uppercase">
                  {param.status.replaceAll("_", " ")}
                </StatusLedBadge>
              </div>
              <p className="font-mono text-sm text-cyan-400 tabular-nums slashed-zero">
                {param.latestValueText ?? "—"}
                {param.unit && param.latestValueText ? ` ${param.unit}` : ""}
              </p>
              <EvidenceReviewLine review={param.evidenceReview} />
              {param.unregistered ? null : param.liveTelemetry ? (
                <p className="mt-1 flex flex-wrap items-center gap-2 text-xs text-muted-foreground">
                  <span className="font-mono">{param.liveTelemetry.tagCode}</span>
                  <span className="font-mono text-cyan-400 tabular-nums slashed-zero">
                    {param.liveTelemetry.liveNumericValue ??
                      (param.liveTelemetry.liveValue != null
                        ? String(param.liveTelemetry.liveValue)
                        : "—")}
                    {param.unit ? ` ${param.unit}` : ""}
                  </span>
                  {param.liveTelemetry.liveQuality ? (
                    <StatusLedBadge
                      tone={param.liveTelemetry.liveQuality.toUpperCase() === "GOOD" ? "good" : "warn"}
                      className="text-compact uppercase"
                    >
                      {param.liveTelemetry.liveQuality}
                    </StatusLedBadge>
                  ) : null}
                  {param.liveTelemetry.stale ? (
                    <StatusLedBadge tone="warn" className="text-compact uppercase">
                      {formatStaleReasonLabel(param.liveTelemetry.staleReason) ?? "STALE"}
                    </StatusLedBadge>
                  ) : null}
                  {param.liveTelemetry.discrepancyFlag ? (
                    <StatusLedBadge tone="warn" className="text-compact uppercase">
                      Discrepancy
                    </StatusLedBadge>
                  ) : null}
                </p>
              ) : null}
              <p className="text-xs text-muted-foreground">
                {param.minValue ?? "—"} – {param.maxValue ?? "—"}
                {param.hasEvidence && param.evidenceUrl ? (
                  <>
                    {" · "}
                    <Link href={param.evidenceUrl} className="underline" target="_blank" rel="noreferrer">
                      Evidence
                    </Link>
                  </>
                ) : null}
              </p>
            </div>
            <div className="flex gap-2">
              {param.unregistered ? null : (
                <Button type="button" size="sm" variant="secondary" onClick={() => onTrend(param)}>
                  Trend
                </Button>
              )}
              {canRequestCorrection && param.latestReadingId ? (
                <CommandButtonWithInfo termId="logbook.request-correction" showDisclosure={false}>
                  <Button
                    type="button"
                    size="sm"
                    variant="secondary"
                    onClick={() => onRequestCorrection(param)}
                  >
                    Request correction
                  </Button>
                </CommandButtonWithInfo>
              ) : null}
            </div>
          </li>
        ))}
      </ul>
    </article>
  );
}