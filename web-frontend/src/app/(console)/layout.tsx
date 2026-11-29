import { Suspense, type ReactNode } from "react";
import { ConsoleShellLayout } from "@/components/ConsoleShellLayout";
import { TelemetryStreamProvider } from "@/components/TelemetryStreamProvider";

export default function ConsoleLayout({ children }: { children: ReactNode }) {
  return (
    <ConsoleShellLayout>
      <Suspense fallback={children}>
        <TelemetryStreamProvider>{children}</TelemetryStreamProvider>
      </Suspense>
    </ConsoleShellLayout>
  );
}