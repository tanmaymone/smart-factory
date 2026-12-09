import { describe, expect, it } from "vitest";
import { findQuickDraftVersionId } from "@/lib/quickRules";
import type { RecipeResponse } from "@/lib/recipeTypes";

describe("findQuickDraftVersionId SF-M69", () => {
  const quickRecipe: RecipeResponse = {
    id: "r-quick",
    siteId: "S1",
    lineId: "L1",
    code: "QUICK",
    name: "Quick rules",
    description: "system:quick-rules",
    ownerActorId: "a1",
    createdAt: "2026-01-01T00:00:00Z",
    versions: [
      {
        id: "v-other-draft",
        recipeId: "r-quick",
        versionNumber: 2,
        status: "DRAFT",
        productFamily: null,
        configHash: null,
        createdBy: "other",
        createdAt: "2026-01-02T00:00:00Z",
        approvedBy: null,
        approvedAt: null,
      },
      {
        id: "v-mine",
        recipeId: "r-quick",
        versionNumber: 3,
        status: "DRAFT",
        productFamily: null,
        configHash: null,
        createdBy: "me",
        createdAt: "2026-01-03T00:00:00Z",
        approvedBy: null,
        approvedAt: null,
      },
    ],
  };

  it("prefers the current actor draft", () => {
    expect(findQuickDraftVersionId([quickRecipe], "me")).toBe("v-mine");
  });

  it("falls back to any draft when actor has none", () => {
    expect(findQuickDraftVersionId([quickRecipe], "unknown")).toBe("v-other-draft");
  });

  it("returns null when no QUICK recipe", () => {
    expect(findQuickDraftVersionId([], "me")).toBeNull();
  });
});