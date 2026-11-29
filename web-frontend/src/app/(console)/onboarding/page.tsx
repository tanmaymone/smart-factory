import { Suspense } from "react";
import { OnboardingConsole, OnboardingConsoleFallback } from "@/components/onboarding/OnboardingConsole";
import { ScadaDottedGlowShell } from "@/components/ScadaDottedGlowShell";

export default function OnboardingPage() {
  return (
    <ScadaDottedGlowShell>
      <div className="mx-auto flex w-full max-w-7xl flex-col gap-4 px-4 py-6 sm:px-6">
        <Suspense fallback={<OnboardingConsoleFallback />}>
          <OnboardingConsole />
        </Suspense>
      </div>
    </ScadaDottedGlowShell>
  );
}
