// @vitest-environment jsdom
import type { ReactElement } from "react";
import { afterEach, describe, expect, it, vi } from "vitest";
import { cleanup, render, screen } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { RecipeLeftRail } from "@/components/recipe/RecipeLeftRail";
import { HelpModeProvider } from "@/components/help/HelpModeProvider";
import type { RecipeResponse } from "@/lib/recipeTypes";

afterEach(() => {
  cleanup();
});

function wrap(ui: ReactElement) {
  return render(<HelpModeProvider defaultDefinitionsVisible={false}>{ui}</HelpModeProvider>);
}

const baseVersion = {
  id: "v1",
  recipeId: "r1",
  versionNumber: 1,
  status: "APPROVED" as const,
  configHash: null,
  createdBy: "",
  createdAt: "",
  approvedBy: null,
  approvedAt: null,
};

function mkRecipe(id: string, code: string, status: "APPROVED" | "ARCHIVED" | "DRAFT"): RecipeResponse {
  return {
    id,
    siteId: "S",
    lineId: "L",
    code,
    name: code,
    description: null,
    ownerActorId: "",
    createdAt: "",
    live: false,
    liveVersionId: null,
    liveEpoch: 0,
    notLiveReason: null,
    liveChangedBy: null,
    liveChangedAt: null,
    versions: [{ ...baseVersion, id: `v-${id}`, recipeId: id, status }],
  };
}

describe("SF-M6R RecipeLeftRail", () => {
  it("keeps archived section collapsed by default", () => {
    wrap(
      <RecipeLeftRail
        recipes={[mkRecipe("r1", "ACTIVE", "APPROVED"), mkRecipe("r2", "OLD", "ARCHIVED")]}
        selectedRecipeId={null}
        targetTagHints={{}}
        canWrite={false}
        onSelectRecipe={vi.fn()}
        onCreateClick={vi.fn()}
      />,
    );
    expect(screen.getByTestId("recipe-rail-archived-toggle")).toHaveAttribute(
      "aria-expanded",
      "false",
    );
    expect(screen.queryByTestId("recipe-rail-archived-list")).not.toBeInTheDocument();
  });

  it("expands archived list on toggle", async () => {
    const user = userEvent.setup();
    wrap(
      <RecipeLeftRail
        recipes={[mkRecipe("r2", "OLD", "ARCHIVED")]}
        selectedRecipeId={null}
        targetTagHints={{}}
        canWrite={false}
        onSelectRecipe={vi.fn()}
        onCreateClick={vi.fn()}
      />,
    );
    await user.click(screen.getByTestId("recipe-rail-archived-toggle"));
    expect(screen.getByTestId("recipe-rail-archived-list")).toBeInTheDocument();
  });

  it("filters recipes by search", async () => {
    const user = userEvent.setup();
    wrap(
      <RecipeLeftRail
        recipes={[mkRecipe("r1", "ALPHA", "APPROVED"), mkRecipe("r2", "BETA", "APPROVED")]}
        selectedRecipeId={null}
        targetTagHints={{}}
        canWrite={false}
        onSelectRecipe={vi.fn()}
        onCreateClick={vi.fn()}
      />,
    );
    await user.type(screen.getByLabelText("Search recipes"), "alpha");
    expect(screen.getByTestId("recipe-rail-row-ALPHA")).toBeInTheDocument();
    expect(screen.queryByTestId("recipe-rail-row-BETA")).not.toBeInTheDocument();
  });

  it("shows full recipe code without single-line truncate class on row", () => {
    wrap(
      <RecipeLeftRail
        recipes={[mkRecipe("r1", "VERY-LONG-RECIPE-CODE", "APPROVED")]}
        selectedRecipeId="r1"
        targetTagHints={{ r1: "TAG1" }}
        canWrite={false}
        onSelectRecipe={vi.fn()}
        onCreateClick={vi.fn()}
      />,
    );
    const label = screen.getByText("VERY-LONG-RECIPE-CODE");
    expect(label.className).toMatch(/break-all/);
    expect(label.className).not.toMatch(/truncate/);
  });
});