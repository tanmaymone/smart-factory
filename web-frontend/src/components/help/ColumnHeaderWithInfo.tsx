"use client";

import type { ReactNode } from "react";
import { InfoDisclosure, type InfoDisclosureProps } from "@/components/help/InfoDisclosure";

export type ColumnHeaderWithInfoProps = InfoDisclosureProps & {
  children: ReactNode;
};

export function ColumnHeaderWithInfo({ children, ...infoProps }: ColumnHeaderWithInfoProps) {
  return (
    <span className="inline-flex items-center gap-1">
      <span>{children}</span>
      <InfoDisclosure {...infoProps} />
    </span>
  );
}