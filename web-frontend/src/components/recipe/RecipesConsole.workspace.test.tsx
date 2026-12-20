// @vitest-environment jsdom
import { describe, expect, it } from "vitest";
import { render, screen } from "@testing-library/react";
import { RecipeWorkspaceGrid } from "@/components/recipe/RecipeWorkspaceGrid";

describe("RecipesConsole workspace layout", () => {
  it("renders three-column workspace regions", () => {
    render(
      <RecipeWorkspaceGrid
        left={<div>left</div>}
        center={<div>center</div>}
        right={<div>right</div>}
      />,
    );
    expect(screen.getByTestId("recipe-workspace-grid")).toBeInTheDocument();
    expect(screen.getByTestId("recipe-workspace-left")).toHaveTextContent("left");
    expect(screen.getByTestId("recipe-workspace-center")).toHaveTextContent("center");
    expect(screen.getByTestId("recipe-workspace-right")).toHaveTextContent("right");
  });

  it("does not render legacy live-signal-strip", () => {
    render(
      <RecipeWorkspaceGrid left={null} center={<div />} right={null} />,
    );
    expect(screen.queryByTestId("live-signal-strip")).not.toBeInTheDocument();
  });
});