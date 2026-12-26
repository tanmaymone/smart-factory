"use client";

import type { ReactNode } from "react";
import { InfoDisclosure, type InfoDisclosureProps } from "@/components/help/InfoDisclosure";
import type { HelpTermId } from "@/lib/help/glossary";

export type BadgeWithInfoProps = Omit<InfoDisclosureProps, "termId" | "termIds"> & {
  termId?: HelpTermId | null;
  termIds?: readonly HelpTermId[];
  children: ReactNode;
};

export function BadgeWithInfo({
  termId,
  termIds,
  children,
  ...infoProps
}: BadgeWithInfoProps) {
  const ids = termIds?.length ? termIds : termId ? [termId] : null;
  if (!ids?.length) {
    return <>{children}</>;
  }
  return (
    <span className="inline-flex items-center gap-1">
      {children}
      <InfoDisclosure termIds={ids} {...infoProps} />
    </span>
  );
}