"use client";

import { Badge } from "@/components/ui/badge";
import { StatusLedBadge } from "@/components/ui/status-led-badge";
import type { ConnectionStatus } from "@/lib/types";
import { BadgeWithInfo } from "@/components/help/BadgeWithInfo";
import type { HelpTermId } from "@/lib/help/glossary";
import { cn } from "@/lib/utils";

const LABELS: Record<ConnectionStatus, string> = {
  connecting: "Connecting",
  live: "Live",
  reconnecting: "Reconnecting",
  disconnected: "Disconnected",
  "at-capacity": "At capacity",
};

const badgeLayout =
  "h-8 w-fit min-w-0 max-w-full shrink-0 justify-center whitespace-nowrap px-2.5 font-medium leading-none";

export function ConnectionHealth({ status }: { status: ConnectionStatus }) {
  const helpTermId: HelpTermId =
    status === "at-capacity" ? "shell.stream.at-capacity" : "shell.stream-pill";

  if (status === "live") {
    return (
      <BadgeWithInfo termId={helpTermId}>
        <StatusLedBadge
          tone="good"
          className={badgeLayout}
          data-testid="connection-health"
          data-status={status}
        >
          {LABELS[status]}
        </StatusLedBadge>
      </BadgeWithInfo>
    );
  }

  const variant =
    status === "reconnecting"
      ? "amber"
      : status === "disconnected" || status === "at-capacity"
        ? "rose"
        : "slate";

  const glow =
    status === "reconnecting"
      ? "glow-amber"
      : status === "disconnected" || status === "at-capacity"
        ? "glow-red"
        : "";

  return (
    <BadgeWithInfo termId={helpTermId}>
      <Badge
        variant={variant}
        className={cn(badgeLayout, "gap-1.5", glow)}
        data-testid="connection-health"
        data-status={status}
      >
        <span
          className={cn(
            "h-1.5 w-1.5 shrink-0 rounded-[1px]",
            status === "reconnecting" && "bg-[#F59E0B]",
            (status === "disconnected" || status === "at-capacity") && "bg-[#EF4444]",
            status === "connecting" && "bg-[#71717A]",
          )}
        />
        {LABELS[status]}
      </Badge>
    </BadgeWithInfo>
  );
}