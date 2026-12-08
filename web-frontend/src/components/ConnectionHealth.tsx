"use client";

import { Badge } from "@/components/ui/badge";
import { StatusLedBadge } from "@/components/ui/status-led-badge";
import type { ConnectionStatus } from "@/lib/types";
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
  if (status === "live") {
    return (
      <StatusLedBadge
        tone="good"
        className={badgeLayout}
        data-testid="connection-health"
        data-status={status}
      >
        {LABELS[status]}
      </StatusLedBadge>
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
  );
}