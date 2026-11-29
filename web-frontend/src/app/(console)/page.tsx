import { Suspense } from "react";
import { LiveConsole, LiveConsoleFallback } from "@/components/LiveConsole";
import { ScadaDottedGlowShell } from "@/components/ScadaDottedGlowShell";

export default function HomePage() {
  return (
    <ScadaDottedGlowShell>
      <div className="mx-auto flex w-full max-w-7xl flex-col gap-4 px-4 py-6 sm:px-6">
        <Suspense fallback={<LiveConsoleFallback />}>
          <LiveConsole />
        </Suspense>
      </div>
    </ScadaDottedGlowShell>
  );
}
