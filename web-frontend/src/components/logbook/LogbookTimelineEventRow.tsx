"use client";

import Link from "next/link";
import { StatusLedBadge } from "@/components/ui/status-led-badge";
import { LogbookUnregisteredBadge } from "@/components/logbook/LogbookUnregisteredBadge";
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

  return (
    <li className="flex flex-col gap-1 border-b border-border py-3 text-sm last:border-b-0">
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
        <Link href={item.reading.evidenceUrl} className="text-xs underline" target="_blank" rel="noreferrer">
          Evidence
        </Link>
      ) : null}
    </li>
  );
}