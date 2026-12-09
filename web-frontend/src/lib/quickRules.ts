import type { RecipeResponse } from "@/lib/recipeTypes";

/** Open DRAFT on the system QUICK recipe, preferring the current actor's draft. */
export function findQuickDraftVersionId(
  recipes: RecipeResponse[],
  actorId: string,
): string | null {
  const quick = recipes.find((r) => r.code === "QUICK");
  if (!quick) return null;
  const mine = quick.versions.find((v) => v.status === "DRAFT" && v.createdBy === actorId);
  if (mine) return mine.id;
  const anyDraft = quick.versions.find((v) => v.status === "DRAFT");
  return anyDraft?.id ?? null;
}