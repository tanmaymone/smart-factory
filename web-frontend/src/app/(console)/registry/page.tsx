import { Suspense } from "react";
import {
  RegistryConsole,
  RegistryConsoleFallback,
} from "@/components/RegistryConsole";
import { ScadaDottedGlowShell } from "@/components/ScadaDottedGlowShell";

export default function RegistryPage() {
  return (
    <ScadaDottedGlowShell>
      <div className="mx-auto flex w-full max-w-7xl flex-col gap-4 px-4 py-6 sm:px-6">
        <Suspense fallback={<RegistryConsoleFallback />}>
          <RegistryConsole />
        </Suspense>
      </div>
    </ScadaDottedGlowShell>
  );
}
