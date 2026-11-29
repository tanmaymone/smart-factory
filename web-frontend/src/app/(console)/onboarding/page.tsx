import { Suspense } from "react";
import { OnboardingConsole, OnboardingConsoleFallback } from "@/components/onboarding/OnboardingConsole";

export default function OnboardingPage() {
  return (
    <Suspense fallback={<OnboardingConsoleFallback />}>
      <OnboardingConsole />
    </Suspense>
  );
}
