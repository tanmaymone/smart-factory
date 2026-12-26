"use client";

import type { ReactNode } from "react";
import { InfoDisclosure, type InfoDisclosureProps } from "@/components/help/InfoDisclosure";
import type { HelpTermId } from "@/lib/help/glossary";
import { Label } from "@/components/ui/label";
import { cn } from "@/lib/utils";

export type LabelWithInfoProps = Omit<InfoDisclosureProps, "termIds"> & {
  htmlFor?: string;
  children: ReactNode;
  labelClassName?: string;
  /** Extra glossary entries merged into one (i) control. */
  mergeTermIds?: readonly HelpTermId[];
};

export function LabelWithInfo({
  htmlFor,
  children,
  labelClassName,
  termId,
  mergeTermIds,
  ...infoProps
}: LabelWithInfoProps) {
  const termIds =
    mergeTermIds?.length && termId
      ? [termId, ...mergeTermIds]
      : mergeTermIds?.length
        ? [...mergeTermIds]
        : undefined;

  return (
    <div className={cn("inline-flex items-center gap-1")}>
      <Label htmlFor={htmlFor} className={labelClassName}>
        {children}
      </Label>
      <InfoDisclosure termId={termIds ? undefined : termId} termIds={termIds} {...infoProps} />
    </div>
  );
}