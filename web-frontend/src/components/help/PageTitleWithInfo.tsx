"use client";

import type { ReactNode } from "react";
import { InfoDisclosure, type InfoDisclosureProps } from "@/components/help/InfoDisclosure";
import { cn } from "@/lib/utils";

export type PageTitleWithInfoProps = InfoDisclosureProps & {
  children: ReactNode;
  className?: string;
};

export function PageTitleWithInfo({ children, className, ...infoProps }: PageTitleWithInfoProps) {
  return (
    <div className={cn("flex items-center gap-2", className)}>
      {children}
      <InfoDisclosure {...infoProps} />
    </div>
  );
}