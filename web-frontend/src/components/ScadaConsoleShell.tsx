import type { ReactNode } from "react";
import { cn } from "@/lib/utils";

/** Shared content frame for control-room views (sidebar layout sets width). */
export const consoleContentClassName =
  "mx-auto flex w-full min-w-0 max-w-[1440px] flex-1 flex-col gap-4 px-6 py-6";

type ScadaConsoleShellProps = {
  children: ReactNode;
  className?: string;
  /** When false, skip the standard content frame (e.g. centered login). */
  frame?: boolean;
};

/**
 * Flat SCADA viewport shell — calm canvas without animated dot fields.
 */
export function ScadaConsoleShell({
  children,
  className,
  frame = true,
}: ScadaConsoleShellProps) {
  return (
    <div className={cn("min-h-screen bg-background", className)}>
      {frame ? <div className={consoleContentClassName}>{children}</div> : children}
    </div>
  );
}