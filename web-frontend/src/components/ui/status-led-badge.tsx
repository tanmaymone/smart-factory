import * as React from "react";
import { Badge, type BadgeProps } from "@/components/ui/badge";
import { cn } from "@/lib/utils";

export type StatusLedTone = "good" | "warn" | "fault" | "idle";

const LED_CLASS: Record<StatusLedTone, string> = {
  good: "bg-[#22C55E]",
  warn: "bg-[#F59E0B]",
  fault: "bg-[#EF4444]",
  idle: "bg-[#71717A]",
};

const VARIANT: Record<StatusLedTone, BadgeProps["variant"]> = {
  good: "statusGood",
  warn: "statusWarn",
  fault: "statusFault",
  idle: "statusIdle",
};

export function StatusLed({
  tone,
  className,
}: {
  tone: StatusLedTone;
  className?: string;
}) {
  return (
    <span
      className={cn("h-1.5 w-1.5 shrink-0 rounded-[1px]", LED_CLASS[tone], className)}
      aria-hidden
    />
  );
}

export function StatusLedBadge({
  tone,
  children,
  className,
  ...props
}: Omit<BadgeProps, "variant"> & { tone: StatusLedTone }) {
  return (
    <Badge variant={VARIANT[tone]} className={cn("gap-1.5", className)} {...props}>
      <StatusLed tone={tone} />
      {children}
    </Badge>
  );
}