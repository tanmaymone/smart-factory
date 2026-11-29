import { Suspense, type ReactNode } from "react";
import { TelemetryStreamProvider } from "@/components/TelemetryStreamProvider";

export default function ConsoleLayout({ children }: { children: ReactNode }) {
  return (
    <Suspense fallback={children}>
      <TelemetryStreamProvider>{children}</TelemetryStreamProvider>
    </Suspense>
  );
}