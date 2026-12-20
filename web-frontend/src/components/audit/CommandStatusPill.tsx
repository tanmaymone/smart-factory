"use client";

import { BadgeWithInfo } from "@/components/help/BadgeWithInfo";
import { Badge } from "@/components/ui/badge";
import {
  commandStatusPillClass,
  commandStatusVariant,
} from "@/lib/commandStatusUi";
import { resolveCommandStatusHelpTerm } from "@/lib/help/resolveHelpTerm";
import { cn } from "@/lib/utils";

export function CommandStatusPill({ status }: { status: string }) {
  return (
    <BadgeWithInfo termId={resolveCommandStatusHelpTerm(status)}>
      <Badge
        variant={commandStatusVariant(status)}
        className={cn("font-mono text-compact uppercase tracking-wide", commandStatusPillClass(status))}
      >
        {status}
      </Badge>
    </BadgeWithInfo>
  );
}