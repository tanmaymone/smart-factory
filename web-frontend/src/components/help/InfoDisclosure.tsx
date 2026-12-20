"use client";

import { useCallback, useEffect, useId, useMemo, useState } from "react";
import { Info } from "lucide-react";
import { Popover, PopoverContent, PopoverTrigger } from "@/components/ui/popover";
import { useHelpModeOptional } from "@/components/help/HelpModeProvider";
import { claimActiveDisclosure, releaseActiveDisclosure } from "@/lib/help/activeDisclosure";
import { getHelpEntry, type HelpEntry, type HelpTermId } from "@/lib/help/glossary";
import { isHighRiskHelpGroup } from "@/lib/help/highRiskHelp";
import { interpolateHelpCopy } from "@/lib/help/interpolateHelpCopy";
import type { HelpCopyVars, InfoDisclosureVariant } from "@/lib/help/types";
import { useHelpDisclosureCue, type HelpDisclosureCue } from "@/components/help/HelpDisclosureCue";
import { cn } from "@/lib/utils";

/** Low-contrast resting state; full contrast on hover, focus, or open popover. */
const DEFINITIONS_CUE_STANDARD =
  "opacity-70 text-muted-foreground/55 hover:opacity-100 hover:text-foreground focus-visible:opacity-100 focus-visible:text-foreground data-[state=open]:opacity-100 data-[state=open]:text-foreground";

/** Quieter resting state for badge-dense screens (e.g. recipes). */
const DEFINITIONS_CUE_MUTED =
  "opacity-40 text-muted-foreground/45 hover:opacity-100 hover:text-foreground focus-visible:opacity-100 focus-visible:text-foreground data-[state=open]:opacity-100 data-[state=open]:text-foreground";

export type InfoDisclosureProps = {
  termId?: HelpTermId;
  termIds?: readonly HelpTermId[];
  variant?: InfoDisclosureVariant;
  align?: "start" | "center" | "end";
  side?: "top" | "right" | "bottom" | "left";
  labels?: HelpCopyVars;
  className?: string;
  /** Overrides default “About {title}” on the trigger (e.g. command buttons). */
  triggerAriaLabel?: string;
  /** Overrides screen-level disclosure cue from `HelpDisclosureCueProvider`. */
  cue?: HelpDisclosureCue;
};

function resolveTermIds(props: InfoDisclosureProps): HelpTermId[] {
  if (props.termIds?.length) {
    return [...props.termIds];
  }
  if (props.termId) {
    return [props.termId];
  }
  throw new Error("InfoDisclosure requires termId or termIds");
}

function HelpEntryBody({ entry, labels }: { entry: HelpEntry; labels?: HelpCopyVars }) {
  const title = interpolateHelpCopy(entry.title, labels);
  const meaning = interpolateHelpCopy(entry.meaning, labels);
  const functionality = interpolateHelpCopy(entry.functionality, labels);
  const safetyNote = entry.safetyNote
    ? interpolateHelpCopy(entry.safetyNote, labels)
    : undefined;
  const example = entry.example ? interpolateHelpCopy(entry.example, labels) : undefined;

  return (
    <section>
      <p className="font-medium text-foreground">{title}</p>
      <div className="mt-2 space-y-2 text-muted-foreground">
        <div>
          <p className="text-compact font-medium uppercase tracking-wide text-muted-foreground">
            Meaning
          </p>
          <p className="text-sm text-secondary-foreground">{meaning}</p>
        </div>
        <div>
          <p className="text-compact font-medium uppercase tracking-wide text-muted-foreground">
            How to use
          </p>
          <p className="text-sm text-secondary-foreground">{functionality}</p>
        </div>
        {safetyNote ? (
          <div>
            <p className="text-compact font-medium uppercase tracking-wide text-amber-500/90">
              Safety
            </p>
            <p className="text-sm text-amber-100/90">{safetyNote}</p>
          </div>
        ) : null}
        {example ? (
          <div>
            <p className="text-compact font-medium uppercase tracking-wide text-muted-foreground">
              Example
            </p>
            <p className="text-sm text-secondary-foreground">{example}</p>
          </div>
        ) : null}
      </div>
    </section>
  );
}

export function InfoDisclosure({
  termId,
  termIds: termIdsProp,
  variant = "console",
  align = "start",
  side = "top",
  labels,
  className,
  triggerAriaLabel,
  cue: cueOverride,
}: InfoDisclosureProps) {
  const termIds = useMemo(
    () => resolveTermIds({ termId, termIds: termIdsProp }),
    [termId, termIdsProp],
  );
  const instanceId = useId();
  const [open, setOpen] = useState(false);
  const helpMode = useHelpModeOptional();
  const contextCue = useHelpDisclosureCue();
  /** When no provider (isolated tests), show icons; app shell always supplies HelpModeProvider. */
  const definitionsVisible = helpMode ? helpMode.definitionsVisible : true;
  const highRisk = isHighRiskHelpGroup(termIds);
  const showTrigger = definitionsVisible || highRisk;
  const cue = cueOverride ?? contextCue;

  const entries = useMemo(() => termIds.map((id) => getHelpEntry(id)), [termIds]);
  const ariaTitle =
    entries.length === 1
      ? interpolateHelpCopy(entries[0].title, labels)
      : entries.map((entry) => interpolateHelpCopy(entry.title, labels)).join("; ");

  const handleOpenChange = useCallback(
    (next: boolean) => {
      setOpen(next);
      if (next) {
        claimActiveDisclosure(instanceId, () => setOpen(false));
      } else {
        releaseActiveDisclosure(instanceId);
      }
    },
    [instanceId],
  );

  const stopBubble = (event: React.SyntheticEvent) => {
    event.stopPropagation();
  };

  useEffect(() => {
    if (!open) {
      return undefined;
    }
    const onKeyDown = (event: KeyboardEvent) => {
      if (event.key !== "Escape") {
        return;
      }
      event.stopPropagation();
      event.preventDefault();
      handleOpenChange(false);
    };
    window.addEventListener("keydown", onKeyDown, true);
    return () => window.removeEventListener("keydown", onKeyDown, true);
  }, [open, handleOpenChange]);

  if (!showTrigger) {
    return null;
  }

  const isField = variant === "field";

  return (
    <Popover open={open} onOpenChange={handleOpenChange}>
      <PopoverTrigger asChild>
        <button
          type="button"
          className={cn(
            "inline-flex shrink-0 items-center justify-center rounded-md border border-transparent text-muted-foreground transition-colors hover:border-border hover:bg-accent hover:text-foreground focus-visible:outline-none focus-visible:ring-1 focus-visible:ring-ring",
            isField ? "min-h-11 min-w-11" : "h-6 w-6",
            definitionsVisible && cue === "standard" && DEFINITIONS_CUE_STANDARD,
            definitionsVisible && cue === "muted" && DEFINITIONS_CUE_MUTED,
            !definitionsVisible && highRisk && "opacity-65 hover:opacity-100",
            className,
          )}
          aria-label={
            triggerAriaLabel ??
            (entries.length === 1 ? `About ${ariaTitle}` : `About ${entries.length} topics`)
          }
          onPointerDown={stopBubble}
          onClick={stopBubble}
        >
          <Info className={cn(isField ? "h-5 w-5" : "h-3.5 w-3.5")} aria-hidden />
        </button>
      </PopoverTrigger>
      <PopoverContent
        side={side}
        align={align}
        collisionPadding={12}
        className={cn(
          "pointer-events-auto z-[60] max-w-sm text-sm",
          entries.length > 1 && "max-w-md",
          isField && "border-amber-900/40 bg-zinc-900 text-zinc-100",
        )}
        onOpenAutoFocus={(event) => event.preventDefault()}
        onEscapeKeyDown={(event) => {
          event.stopPropagation();
          handleOpenChange(false);
        }}
        onPointerDown={stopBubble}
        onClick={stopBubble}
      >
        <div
          className={cn(entries.length > 1 && "max-h-[min(70vh,28rem)] space-y-0 overflow-y-auto")}
        >
          {entries.map((entry, index) => (
            <div
              key={entry.id}
              className={cn(index > 0 && "mt-4 border-t border-border/60 pt-4")}
            >
              <HelpEntryBody entry={entry} labels={labels} />
            </div>
          ))}
        </div>
      </PopoverContent>
    </Popover>
  );
}