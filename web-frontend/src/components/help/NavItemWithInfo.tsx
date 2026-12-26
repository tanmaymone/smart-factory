"use client";

import type { ReactNode } from "react";
import { InfoDisclosure, type InfoDisclosureProps } from "@/components/help/InfoDisclosure";
import type { HelpTermId } from "@/lib/help/glossary";
import { cn } from "@/lib/utils";

type NavItemWithInfoProps = {
  link: ReactNode;
  termId: HelpTermId;
  infoProps?: Omit<InfoDisclosureProps, "termId">;
  className?: string;
};

export function NavItemWithInfo({
  link,
  termId,
  infoProps,
  className,
}: NavItemWithInfoProps) {
  return (
    <div className={cn("flex items-center justify-between gap-1", className)}>
      <span className="min-w-0 flex-1">{link}</span>
      <InfoDisclosure termId={termId} {...infoProps} />
    </div>
  );
}