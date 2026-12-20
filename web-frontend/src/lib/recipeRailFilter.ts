import { isArchivedLineRecipe } from "@/lib/recipeListOrdering";
import type { RecipeResponse } from "@/lib/recipeTypes";
import { sortRecipeVersionsForDisplay } from "@/lib/recipeListOrdering";

export type RecipeStatusFilter = "ALL" | "LIVE" | "DRAFT" | "APPROVED";

export function partitionLineRecipes(recipes: RecipeResponse[]): {
  active: RecipeResponse[];
  archivedOnly: RecipeResponse[];
} {
  const active: RecipeResponse[] = [];
  const archivedOnly: RecipeResponse[] = [];
  for (const r of recipes) {
    if (isArchivedLineRecipe(r)) archivedOnly.push(r);
    else active.push(r);
  }
  return { active, archivedOnly };
}

export function filterRecipesForRail(
  recipes: RecipeResponse[],
  query: string,
  statusFilter: RecipeStatusFilter,
): RecipeResponse[] {
  const q = query.trim().toLowerCase();
  return recipes.filter((r) => {
    if (q) {
      const hay = `${r.code} ${r.name}`.toLowerCase();
      if (!hay.includes(q)) return false;
    }
    if (statusFilter === "ALL") return true;
    if (statusFilter === "LIVE") return r.live;
    const ordered = sortRecipeVersionsForDisplay(r.versions);
    const draft = ordered.find((v) => v.status === "DRAFT");
    const approved = ordered.find((v) => v.status === "APPROVED");
    if (statusFilter === "DRAFT") return draft != null;
    if (statusFilter === "APPROVED") return approved != null;
    return true;
  });
}

export function primaryVersionForRecipe(recipe: RecipeResponse) {
  const ordered = sortRecipeVersionsForDisplay(recipe.versions);
  return (
    ordered.find((v) => v.status === "DRAFT") ??
    ordered.find((v) => v.status === "APPROVED") ??
    ordered[0]
  );
}