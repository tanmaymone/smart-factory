"use client";

import { useState, type ReactNode } from "react";
import { ChevronDown } from "lucide-react";
import { cn } from "@/lib/utils";

export function HmiCollapsibleSection({
  title,
  sectionId,
  defaultExpanded = false,
  expanded: expandedProp,
  onExpandedChange,
  collapseAnimated = false,
  collapsible = true,
  children,
  className,
  bodyClassName,
}: {
  title: string;
  sectionId: string;
  defaultExpanded?: boolean;
  expanded?: boolean;
  onExpandedChange?: (expanded: boolean) => void;
  collapseAnimated?: boolean;
  /** When false, section stays open and the header is not a toggle. */
  collapsible?: boolean;
  children: ReactNode;
  className?: string;
  bodyClassName?: string;
}) {
  const [uncontrolledExpanded, setUncontrolledExpanded] = useState(defaultExpanded);
  const controlled = expandedProp !== undefined;
  const expanded = !collapsible ? true : controlled ? expandedProp : uncontrolledExpanded;

  const setExpanded = (next: boolean) => {
    if (!collapsible) return;
    if (!controlled) setUncontrolledExpanded(next);
    onExpandedChange?.(next);
  };

  const headerClassName =
    "flex w-full items-center justify-between gap-2 py-1 text-left text-xs font-medium uppercase text-muted-foreground";

  const body = (
    <div id={sectionId} className={cn("flex flex-col gap-1", bodyClassName)}>
      {children}
    </div>
  );

  return (
    <div className={cn("border-t border-border pt-2 first:border-t-0 first:pt-0", className)}>
      {collapsible ? (
        <button
          type="button"
          className={cn(headerClassName, "hover:text-foreground")}
          aria-expanded={expanded}
          aria-controls={sectionId}
          onClick={() => setExpanded(!expanded)}
        >
          {title}
          <ChevronDown
            className={cn(
              "h-3.5 w-3.5 shrink-0 transition-transform duration-150",
              expanded && "rotate-180",
            )}
            aria-hidden
          />
        </button>
      ) : (
        <div className={headerClassName} aria-controls={sectionId}>
          {title}
        </div>
      )}
      {collapseAnimated ? (
        <div
          className={cn(
            "grid transition-[grid-template-rows] duration-150 ease-out",
            expanded ? "grid-rows-[1fr]" : "grid-rows-[0fr]",
          )}
          aria-hidden={!expanded}
        >
          <div className="min-h-0 overflow-hidden">
            <div
              className={cn(
                "mt-1 transition-[opacity,transform] duration-150 ease-out origin-top",
                expanded ? "opacity-100 scale-y-100" : "pointer-events-none opacity-0 scale-y-0",
              )}
            >
              {body}
            </div>
          </div>
        </div>
      ) : expanded ? (
        <div className="mt-1">{body}</div>
      ) : null}
    </div>
  );
}