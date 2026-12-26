import { describe, expect, it } from "vitest";
import { filterRecipesForRail, partitionLineRecipes } from "@/lib/recipeRailFilter";
import type { RecipeResponse } from "@/lib/recipeTypes";

function recipe(
  id: string,
  code: string,
  opts: { live?: boolean; versions: RecipeResponse["versions"] },
): RecipeResponse {
  return {
    id,
    siteId: "S",
    lineId: "L",
    code,
    name: code,
    description: null,
    ownerActorId: "a",
    createdAt: "",
    live: opts.live ?? false,
    liveVersionId: null,
    liveEpoch: 0,
    notLiveReason: null,
    liveChangedBy: null,
    liveChangedAt: null,
    versions: opts.versions,
  };
}

describe("recipeRailFilter", () => {
  it("partitions archived-only recipes", () => {
    const active = recipe("1", "A", {
      versions: [{ id: "v1", recipeId: "1", versionNumber: 1, status: "APPROVED", configHash: null, createdBy: "", createdAt: "", approvedBy: null, approvedAt: null }],
    });
    const archived = recipe("2", "Z", {
      versions: [{ id: "v2", recipeId: "2", versionNumber: 1, status: "ARCHIVED", configHash: null, createdBy: "", createdAt: "", approvedBy: null, approvedAt: null }],
    });
    const { active: a, archivedOnly } = partitionLineRecipes([archived, active]);
    expect(a.map((r) => r.code)).toEqual(["A"]);
    expect(archivedOnly.map((r) => r.code)).toEqual(["Z"]);
  });

  it("filters by search query and live", () => {
    const live = recipe("1", "FOO", {
      live: true,
      versions: [{ id: "v1", recipeId: "1", versionNumber: 1, status: "APPROVED", configHash: null, createdBy: "", createdAt: "", approvedBy: null, approvedAt: null }],
    });
    const other = recipe("2", "BAR", {
      versions: [{ id: "v2", recipeId: "2", versionNumber: 1, status: "DRAFT", configHash: null, createdBy: "", createdAt: "", approvedBy: null, approvedAt: null }],
    });
    expect(filterRecipesForRail([live, other], "foo", "ALL")).toHaveLength(1);
    expect(filterRecipesForRail([live, other], "", "LIVE")).toEqual([live]);
  });
});