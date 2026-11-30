"use client";

import { useState } from "react";
import { Check, ChevronDown, Copy } from "lucide-react";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Checkbox } from "@/components/ui/checkbox";
import { severityBadgeLabel, snippetKind } from "@/lib/preCutoverChecklist";
import type { PreCutoverChecklistItem } from "@/lib/types";
import { cn } from "@/lib/utils";

export function PreCutoverChecklistItemRow({
  item,
  checked,
  onToggle,
}: {
  item: PreCutoverChecklistItem;
  checked: boolean;
  onToggle: (checked: boolean) => void;
}) {
  const [detailsOpen, setDetailsOpen] = useState(false);
  const [copied, setCopied] = useState(false);
  const snippet = snippetKind(item.verificationCommand);

  const onCopy = async () => {
    if (!item.verificationCommand) return;
    try {
      await navigator.clipboard.writeText(item.verificationCommand);
      setCopied(true);
      window.setTimeout(() => setCopied(false), 1500);
    } catch {
      setCopied(false);
    }
  };

  return (
    <li
      className={cn(
        "rounded-md border bg-background/50 p-3 transition-colors",
        checked ? "border-emerald-500/30 bg-emerald-500/5" : "border-border",
      )}
    >
      <div className="flex flex-wrap items-start gap-2">
        <Checkbox
          id={`chk-${item.id}`}
          checked={checked}
          onCheckedChange={(value) => onToggle(value === true)}
        />
        <div className="min-w-0 flex-1">
          <label htmlFor={`chk-${item.id}`} className="text-sm text-foreground">
            {item.title}
          </label>
          <p className="mt-1 text-sm text-muted-foreground">{item.description}</p>
        </div>
        <Badge className="border-border bg-accent text-secondary-foreground">
          {severityBadgeLabel(item.severity)}
        </Badge>
      </div>
      {snippet === "copyable" && item.verificationCommand ? (
        <div className="mt-2 flex items-start gap-1 rounded border border-border bg-background p-2">
          <pre className="mono min-w-0 flex-1 whitespace-pre-wrap break-words font-mono text-xs text-cyan-400 tabular-nums">
            {item.verificationCommand}
          </pre>
          <Button
            type="button"
            variant="ghost"
            size="sm"
            className="h-7 w-7 shrink-0 px-0 text-muted-foreground hover:text-foreground"
            aria-label="Copy command"
            onClick={() => void onCopy()}
          >
            {copied ? (
              <Check className="h-3.5 w-3.5 text-emerald-400" aria-hidden />
            ) : (
              <Copy className="h-3.5 w-3.5" aria-hidden />
            )}
          </Button>
        </div>
      ) : null}
      {snippet === "prose" && item.verificationCommand ? (
        <p className="mt-2 text-sm text-muted-foreground">{item.verificationCommand}</p>
      ) : null}
      <Button
        type="button"
        variant="ghost"
        size="sm"
        className="mt-2 h-7 gap-1 px-0 text-compact text-muted-foreground hover:text-foreground"
        onClick={() => setDetailsOpen((value) => !value)}
      >
        <ChevronDown
          className={cn("h-3.5 w-3.5 transition-transform", detailsOpen ? "rotate-180" : "")}
          aria-hidden
        />
        Verification details
      </Button>
      {detailsOpen ? (
        <dl className="mt-2 space-y-2 border-t border-border pt-2 text-sm text-muted-foreground">
          <DetailBlock label="Pass criteria" body={item.passCriteria} />
          <DetailBlock label="Current posture" body={item.currentDevPosture} />
          <DetailBlock label="Production requirement" body={item.productionRequirement} />
        </dl>
      ) : null}
    </li>
  );
}

function DetailBlock({ label, body }: { label: string; body: string }) {
  if (!body.trim()) return null;
  return (
    <div>
      <dt className="text-muted-foreground">{label}</dt>
      <dd className="mt-0.5 text-muted-foreground">{body}</dd>
    </div>
  );
}