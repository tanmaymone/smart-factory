import { describe, expect, it } from "vitest";
import {
  isArchivedLineRecipe,
  sortLineRecipes,
  sortRecipeVersionsForDisplay,
} from "@/lib/recipeListOrdering";
import type { RecipeResponse, RecipeVersionSummaryResponse } from "@/lib/recipeTypes";

function recipe(
  code: string,
  opts: { live?: boolean; versions: RecipeVersionSummaryResponse["status"][] },
): RecipeResponse {
  return {
    id: code,
    siteId: "S",
    lineId: "L",
    code,
    name: code,
    description: null,
    ownerActorId: "actor",
    createdAt: "2026-01-01T00:00:00Z",
    live: opts.live ?? false,
    liveVersionId: null,
    liveEpoch: 0,
    notLiveReason: null,
    liveChangedBy: null,
    liveChangedAt: null,
    versions: opts.versions.map((status, i) => ({
      id: `${code}-v${i + 1}`,
      recipeId: code,
      versionNumber: i + 1,
      status,
      configHash: null,
      createdBy: "actor",
      createdAt: "2026-01-01T00:00:00Z",
      approvedBy: null,
      approvedAt: null,
    })),
  };
}

describe("recipeListOrdering", () => {
  it("detects history-only recipes", () => {
    expect(isArchivedLineRecipe(recipe("A", { versions: ["ARCHIVED"] }))).toBe(true);
    expect(isArchivedLineRecipe(recipe("B", { versions: ["DRAFT"] }))).toBe(false);
    expect(isArchivedLineRecipe(recipe("C", { versions: ["APPROVED", "ARCHIVED"] }))).toBe(false);
  });

  it("lists active recipes before archived and live before non-live active", () => {
    const ordered = sortLineRecipes([
      recipe("Z-ARCH", { versions: ["ARCHIVED"] }),
      recipe("B-DRAFT", { versions: ["DRAFT"] }),
      recipe("A-LIVE", { live: true, versions: ["APPROVED"] }),
      recipe("M-ARCH", { versions: ["ARCHIVED", "ARCHIVED"] }),
    ]).map((r) => r.code);
    expect(ordered).toEqual(["A-LIVE", "B-DRAFT", "M-ARCH", "Z-ARCH"]);
  });

  it("orders version chips with archived last", () => {
    const versions: RecipeVersionSummaryResponse[] = [
      {
        id: "3",
        recipeId: "r",
        versionNumber: 3,
        status: "ARCHIVED",
        configHash: null,
        createdBy: "a",
        createdAt: "2026-01-01T00:00:00Z",
        approvedBy: null,
        approvedAt: null,
      },
      {
        id: "2",
        recipeId: "r",
        versionNumber: 2,
        status: "APPROVED",
        configHash: null,
        createdBy: "a",
        createdAt: "2026-01-01T00:00:00Z",
        approvedBy: null,
        approvedAt: null,
      },
      {
        id: "1",
        recipeId: "r",
        versionNumber: 1,
        status: "ARCHIVED",
        configHash: null,
        createdBy: "a",
        createdAt: "2026-01-01T00:00:00Z",
        approvedBy: null,
        approvedAt: null,
      },
    ];
    expect(sortRecipeVersionsForDisplay(versions).map((v) => v.versionNumber)).toEqual([2, 3, 1]);
  });
});