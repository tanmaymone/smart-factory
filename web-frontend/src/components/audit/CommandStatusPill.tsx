"use client";

import { Badge } from "@/components/ui/badge";
import {
  commandStatusPillClass,
  commandStatusVariant,
} from "@/lib/commandStatusUi";
import { cn } from "@/lib/utils";

export function CommandStatusPill({ status }: { status: string }) {
  return (
    <Badge
      variant={commandStatusVariant(status)}
      className={cn("font-mono text-compact uppercase tracking-wide", commandStatusPillClass(status))}
    >
      {status}
    </Badge>
  );
}