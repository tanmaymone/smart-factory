"use client";

import { StatusLedBadge } from "@/components/ui/status-led-badge";
import { LogbookUnregisteredBadge } from "@/components/logbook/LogbookUnregisteredBadge";
import { EvidenceReviewLine } from "@/components/logbook/EvidenceReviewLine";
import type { ShiftTimelineItem } from "@/lib/logbookTypes";
import { formatTimestamp } from "@/lib/format";

function eventTone(eventType: ShiftTimelineItem["eventType"]) {
  if (eventType === "COMMAND_AUDIT") return "idle" as const;
  if (eventType === "READING_CORRECTION") return "warn" as const;
  return "good" as const;
}

export function LogbookTimelineEventRow({ item }: { item: ShiftTimelineItem }) {
  const detail =
    item.eventType === "COMMAND_AUDIT" && item.command
      ? `→ ${item.command.requestedValue} (${item.command.status})`
      : item.eventType === "ROUND_READING" && item.reading
        ? `${item.reading.valueText ?? item.reading.valueNumeric ?? "—"}`
        : item.eventType === "READING_CORRECTION" && item.correction
          ? `${item.correction.priorValueText} → ${item.correction.newValueText ?? "deleted"}`
          : null;

  const accent =
    item.eventType === "COMMAND_AUDIT"
      ? "border-l-zinc-500"
      : item.eventType === "READING_CORRECTION"
        ? "border-l-amber-500"
        : "border-l-emerald-500";

  return (
    <li
      className={`flex flex-col gap-1 border-b border-border border-l-4 py-3 pl-3 text-sm last:border-b-0 ${accent}`}
    >
      <div className="flex flex-wrap items-center gap-2">
        <StatusLedBadge tone={eventTone(item.eventType)} className="text-compact uppercase">
          {item.eventType.replaceAll("_", " ")}
        </StatusLedBadge>
        {item.reading?.unregistered || item.correction?.unregistered ? <LogbookUnregisteredBadge /> : null}
        <time className="text-xs text-muted-foreground">{formatTimestamp(item.occurredAt)}</time>
        <span className="font-mono text-xs text-muted-foreground">{item.actorId}</span>
      </div>
      <p className="text-foreground">{item.summary}</p>
      {detail ? <p className="font-mono text-compact text-cyan-400 tabular-nums slashed-zero">{detail}</p> : null}
      {item.reading?.evidenceUrl ? (
        <div className="flex flex-col gap-1">
          {/* eslint-disable-next-line @next/next/no-img-element */}
          <img
            src={item.reading.evidenceUrl}
            alt=""
            className="max-h-24 max-w-xs border border-border object-contain"
          />
          <EvidenceReviewLine review={item.reading.evidenceReview} />
        </div>
      ) : null}
    </li>
  );
}