import { Suspense } from "react";
import { RecipesConsole, RecipesConsoleFallback } from "@/components/recipe/RecipesConsole";

export default function RecipesPage() {
  return (
    <Suspense fallback={<RecipesConsoleFallback />}>
      <RecipesConsole />
    </Suspense>
  );
}