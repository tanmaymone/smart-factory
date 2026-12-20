import { Suspense } from "react";
import { HelpDisclosureCueProvider } from "@/components/help/HelpDisclosureCue";
import { RecipesConsole, RecipesConsoleFallback } from "@/components/recipe/RecipesConsole";

export default function RecipesPage() {
  return (
    <HelpDisclosureCueProvider cue="muted">
      <Suspense fallback={<RecipesConsoleFallback />}>
        <RecipesConsole />
      </Suspense>
    </HelpDisclosureCueProvider>
  );
}