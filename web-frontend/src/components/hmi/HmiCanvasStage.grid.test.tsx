// @vitest-environment jsdom
import { cleanup, render, screen } from "@testing-library/react";
import { afterEach, describe, expect, it } from "vitest";
import { HmiCanvasStage } from "@/components/hmi/HmiCanvasStage";

afterEach(() => cleanup());

describe("SF-M72 canvas grid overlay", () => {
  it("mounts a light grid on the canvas when Grid is checked", () => {
    render(
      <HmiCanvasStage
        canvasWidth={1280}
        canvasHeight={720}
        hasBackground={false}
        elements={[]}
        showGrid
        gridSpacing={8}
        renderElement={() => null}
      />,
    );
    const grid = screen.getByTestId("hmi-canvas-grid");
    expect(grid.tagName.toLowerCase()).toBe("svg");
    expect(grid.getAttribute("viewBox")).toBe("0 0 1280 720");
    const rules = grid.querySelectorAll("path");
    expect(rules).toHaveLength(1);
    expect(rules[0]?.getAttribute("d")).toContain("M40 0V720");
    expect(rules[0]?.getAttribute("d")).not.toContain("M8 0V720");
    expect(rules[0]?.getAttribute("stroke")).toBe("rgba(198, 206, 216, 0.9)");
  });

  it("omits the grid when Grid is unchecked", () => {
    render(
      <HmiCanvasStage
        canvasWidth={1280}
        canvasHeight={720}
        hasBackground={false}
        elements={[]}
        showGrid={false}
        renderElement={() => null}
      />,
    );
    expect(screen.queryByTestId("hmi-canvas-grid")).toBeNull();
  });
});
