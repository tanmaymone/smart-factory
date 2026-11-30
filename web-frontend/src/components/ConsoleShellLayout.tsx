import { Suspense, type ReactNode } from "react";
import {
  ConsoleSidebar,
  ConsoleSidebarFallback,
} from "@/components/ConsoleSidebar";
import { consoleContentClassName } from "@/components/ScadaConsoleShell";
import { cn } from "@/lib/utils";

/** Shared chrome: collapsible left nav + main content column. */
export function ConsoleShellLayout({ children }: { children: ReactNode }) {
  return (
    <div className="flex min-h-screen bg-background">
      <Suspense fallback={<ConsoleSidebarFallback />}>
        <ConsoleSidebar />
      </Suspense>
      <div className={cn(consoleContentClassName, "scada-grid-bg")}>{children}</div>
    </div>
  );
}