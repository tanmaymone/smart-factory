// @vitest-environment jsdom
import { describe, expect, it } from "vitest";
import { render, screen } from "@testing-library/react";
import { RecipeActionReadOnly } from "@/components/recipe/RecipeActionReadOnly";
import { RecipeConditionReadOnly } from "@/components/recipe/RecipeConditionReadOnly";

describe("SF-M6R RecipeReadOnlySpec", () => {
  it("renders condition chips without form inputs", () => {
    render(
      <RecipeConditionReadOnly
        condition={{
          type: "PREDICATE",
          metric: "VALUE",
          tagCode: "T1",
          operator: "GT",
          threshold: 10,
          low: null,
          high: null,
          minR2: null,
        }}
      />,
    );
    expect(screen.getByTestId("recipe-condition-readonly")).toBeInTheDocument();
    expect(screen.queryByRole("textbox")).not.toBeInTheDocument();
    expect(screen.queryByRole("combobox")).not.toBeInTheDocument();
  });

  it("uses idle-friendly read-only action bar for archived context", () => {
    render(
      <RecipeActionReadOnly
        action={{ targetTagCode: "MV", targetValue: 100, maxDeltaPerCommand: 5 }}
        dwellSeconds={0}
        cooldownSeconds={30}
      />,
    );
    expect(screen.getByTestId("recipe-action-readonly")).toHaveTextContent("MV");
    expect(screen.getByTestId("recipe-action-readonly")).toHaveTextContent("100");
    expect(screen.getByTestId("recipe-action-readonly")).toHaveTextContent("30 s");
  });
});