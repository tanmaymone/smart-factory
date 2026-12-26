import { Suspense, type ReactNode } from "react";
import { ConsoleShellLayout } from "@/components/ConsoleShellLayout";
import { TelemetryStreamProvider } from "@/components/TelemetryStreamProvider";
import { RecipeInterventionToast } from "@/components/recipe/RecipeInterventionToast";

export default function ConsoleLayout({ children }: { children: ReactNode }) {
  return (
    <ConsoleShellLayout>
      <Suspense fallback={children}>
        <TelemetryStreamProvider>
          <RecipeInterventionToast />
          {children}
        </TelemetryStreamProvider>
      </Suspense>
    </ConsoleShellLayout>
  );
}