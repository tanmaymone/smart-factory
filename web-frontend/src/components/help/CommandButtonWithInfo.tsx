"use client";

import { cloneElement, isValidElement, type ReactElement, type ReactNode } from "react";
import { InfoDisclosure, type InfoDisclosureProps } from "@/components/help/InfoDisclosure";
import { useHelpModeOptional } from "@/components/help/HelpModeProvider";
import type { HelpTermId } from "@/lib/help/glossary";
import { isHighRiskHelpGroup } from "@/lib/help/highRiskHelp";
import { cn } from "@/lib/utils";

const helpRingProminent =
  "ring-1 ring-cyan-500/35 shadow-[inset_0_1px_0_0_rgba(255,255,255,0.04)]";
const helpRingSubtle = "ring-1 ring-border/80";

export type CommandButtonWithInfoProps = Omit<InfoDisclosureProps, "termId" | "termIds"> & {
  termId?: HelpTermId;
  termIds?: readonly HelpTermId[];
  /**
   * When false, hide the (i) unless Definitions mode is on (default true shows (i) in Definitions
   * or when high-risk with subtle cue off).
   */
  showDisclosure?: boolean;
  /** Shared (i) nearby — ring in Definitions mode but never a per-button icon. */
  suppressAdjacentIcon?: boolean;
  children: ReactElement<{ className?: string; children?: ReactNode }>;
  className?: string;
};

function resolveTermIds(termId?: HelpTermId, termIds?: readonly HelpTermId[]): HelpTermId[] {
  if (termIds?.length) {
    return [...termIds];
  }
  if (termId) {
    return [termId];
  }
  return [];
}

export function CommandButtonWithInfo({
  termId,
  termIds,
  showDisclosure = true,
  suppressAdjacentIcon = false,
  children,
  className,
  ...infoProps
}: CommandButtonWithInfoProps) {
  const ids = resolveTermIds(termId, termIds);
  if (!ids.length || !isValidElement(children)) {
    return children;
  }

  const actionLabel =
    typeof children.props.children === "string" ? children.props.children.trim() : undefined;
  const triggerAriaLabel =
    infoProps.triggerAriaLabel ?? (actionLabel ? `Help for ${actionLabel}` : undefined);

  const helpMode = useHelpModeOptional();
  const definitionsVisible = helpMode ? helpMode.definitionsVisible : true;
  const highRisk = isHighRiskHelpGroup(ids);
  const showIcon =
    !suppressAdjacentIcon &&
    (definitionsVisible || (showDisclosure && highRisk));
  const highlight = definitionsVisible || highRisk;

  const enhanced = cloneElement(children, {
    className: cn(
      children.props.className,
      highlight && definitionsVisible && helpRingProminent,
      highlight && !definitionsVisible && helpRingSubtle,
    ),
  });

  if (!showIcon) {
    return highlight ? enhanced : children;
  }

  return (
    <span className={cn("inline-flex max-w-full items-center gap-1", className)}>
      {enhanced}
      <InfoDisclosure
        termIds={ids}
        triggerAriaLabel={triggerAriaLabel}
        className="h-6 w-6 shrink-0"
        {...infoProps}
      />
    </span>
  );
}