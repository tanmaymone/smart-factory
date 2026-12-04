"use client";

import { useState } from "react";
import { ChevronDown } from "lucide-react";
import { ChecklistTechnicalText } from "@/components/onboarding/ChecklistTechnicalText";
import { PreCutoverChecklistSnippet } from "@/components/onboarding/PreCutoverChecklistSnippet";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Checkbox } from "@/components/ui/checkbox";
import {
  devSimulatorNoteLabel,
  severityBadgeLabel,
  snippetKind,
  splitPassCriteria,
  type ChecklistShell,
} from "@/lib/preCutoverChecklist";
import type { PreCutoverChecklistItem } from "@/lib/types";
import { cn } from "@/lib/utils";

export function PreCutoverChecklistItemRow({
  item,
  checked,
  onToggle,
  hideRequiredBadge,
  siteId,
  shell,
  expanded,
  onExpandedChange,
}: {
  item: PreCutoverChecklistItem;
  checked: boolean;
  onToggle: (checked: boolean) => void;
  hideRequiredBadge: boolean;
  siteId: string;
  shell: ChecklistShell;
  expanded: boolean;
  onExpandedChange: (open: boolean) => void;
}) {
  const [detailsOpen, setDetailsOpen] = useState(false);
  const snippet = snippetKind(item.verificationCommand);
  const compact = checked && !expanded;
  const passBullets = splitPassCriteria(item.passCriteria);
  const devNote = devSimulatorNoteLabel(item.description, item.currentDevPosture);

  const handleCheck = (value: boolean) => {
    onToggle(value);
    if (value) onExpandedChange(false);
  };

  return (
    <li
      className={cn(
        "rounded-md border bg-background/50 p-3 transition-colors",
        checked ? "border-emerald-500/30 bg-emerald-500/5" : "border-border",
      )}
    >
      <div className="flex gap-2">
        <Checkbox
          id={`chk-${item.id}`}
          checked={checked}
          onCheckedChange={(value) => handleCheck(value === true)}
          className="mt-0.5 shrink-0"
        />
        <div className="min-w-0 flex-1">
          <div className="flex flex-wrap items-start gap-2">
            <label htmlFor={`chk-${item.id}`} className="min-w-0 flex-1 text-sm text-foreground">
              {item.title}
            </label>
            {!hideRequiredBadge && item.severity !== "CUTOVER_BLOCKER" ? (
              <Badge className="shrink-0 border-border bg-accent text-secondary-foreground">
                {severityBadgeLabel(item.severity)}
              </Badge>
            ) : null}
            {compact ? <span className="text-compact text-emerald-400">Verified</span> : null}
            {compact ? (
              <Button
                type="button"
                variant="ghost"
                size="sm"
                className="h-7 w-7 shrink-0 px-0"
                aria-label="Expand verified item"
                onClick={() => onExpandedChange(true)}
              >
                <ChevronDown className="h-3.5 w-3.5" aria-hidden />
              </Button>
            ) : null}
          </div>
          {!compact ? (
            <>
              <p className="mt-1 text-sm text-muted-foreground">
                <ChecklistTechnicalText text={item.description} />
              </p>
              {snippet === "copyable" && item.verificationCommand ? (
                <PreCutoverChecklistSnippet
                  rawCommand={item.verificationCommand}
                  siteId={siteId}
                  shell={shell}
                />
              ) : null}
              {snippet === "prose" && item.verificationCommand ? (
                <p className="mt-2 text-sm text-muted-foreground">
                  <ChecklistTechnicalText text={item.verificationCommand} />
                </p>
              ) : null}
              {item.productionRequirement.trim() ? (
                <DetailSection label="Production requirement" body={item.productionRequirement} />
              ) : null}
              {passBullets.length > 0 ? (
                <div className="mt-2">
                  <p className="text-xs font-semibold uppercase tracking-wider text-muted-foreground">
                    Pass criteria
                  </p>
                  <ul className="mt-1 list-disc space-y-1 pl-4 text-sm text-muted-foreground">
                    {passBullets.map((line) => (
                      <li key={line}>
                        <ChecklistTechnicalText text={line} />
                      </li>
                    ))}
                  </ul>
                </div>
              ) : null}
              {item.currentDevPosture.trim() || devNote ? (
                <Button
                  type="button"
                  variant="ghost"
                  size="sm"
                  className="mt-2 h-7 gap-1 px-0 text-compact text-muted-foreground hover:text-foreground"
                  onClick={() => setDetailsOpen((v) => !v)}
                >
                  <ChevronDown
                    className={cn("h-3.5 w-3.5 transition-transform", detailsOpen ? "rotate-180" : "")}
                    aria-hidden
                  />
                  Developer context
                </Button>
              ) : null}
              {detailsOpen ? (
                <div className="mt-2 border-t border-border pt-2 text-sm text-muted-foreground">
                  {devNote ? (
                    <p className="mb-1 text-xs italic text-muted-foreground">{devNote}</p>
                  ) : null}
                  <ChecklistTechnicalText text={item.currentDevPosture} />
                </div>
              ) : null}
            </>
          ) : null}
        </div>
      </div>
    </li>
  );
}

function DetailSection({ label, body }: { label: string; body: string }) {
  return (
    <div className="mt-2">
      <p className="text-xs font-semibold uppercase tracking-wider text-muted-foreground">{label}</p>
      <p className="mt-0.5 text-sm text-muted-foreground">
        <ChecklistTechnicalText text={body} />
      </p>
    </div>
  );
}