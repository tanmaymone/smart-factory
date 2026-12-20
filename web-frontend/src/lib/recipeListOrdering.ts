import type { RecipeResponse, RecipeVersionSummaryResponse } from "@/lib/recipeTypes";

/** Recipe with no editable or approvable version — history-only in the sidebar. */
export function isArchivedLineRecipe(recipe: RecipeResponse): boolean {
  return !recipe.versions.some((v) => v.status === "DRAFT" || v.status === "APPROVED");
}

const VERSION_STATUS_RANK: Record<string, number> = {
  DRAFT: 0,
  APPROVED: 1,
  ARCHIVED: 2,
};

export function sortLineRecipes(recipes: RecipeResponse[]): RecipeResponse[] {
  return [...recipes].sort((a, b) => {
    const aArchived = isArchivedLineRecipe(a);
    const bArchived = isArchivedLineRecipe(b);
    if (aArchived !== bArchived) return aArchived ? 1 : -1;
    if (!aArchived && !bArchived && a.live !== b.live) {
      if (a.live) return -1;
      if (b.live) return 1;
    }
    return a.code.localeCompare(b.code);
  });
}

export function sortRecipeVersionsForDisplay(
  versions: RecipeVersionSummaryResponse[],
): RecipeVersionSummaryResponse[] {
  return [...versions].sort((a, b) => {
    const rankA = VERSION_STATUS_RANK[a.status] ?? 3;
    const rankB = VERSION_STATUS_RANK[b.status] ?? 3;
    if (rankA !== rankB) return rankA - rankB;
    return b.versionNumber - a.versionNumber;
  });
}