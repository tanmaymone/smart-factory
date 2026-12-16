import { describe, expect, it } from "vitest";
import { hmiCanvasGridPaths, hmiGridStep } from "@/lib/hmi/canvasGrid";

describe("SF-M72 hmi canvas grid", () => {
  it("draws only the bright rule every fifth snap step", () => {
    const grid = hmiCanvasGridPaths(8, 1280, 720);
    expect(grid.d).toContain("M40 0V720");
    expect(grid.d).toContain("M0 40H1280");
    expect(grid.d).not.toContain("M8 0V720");
    expect(grid.stroke).toBe("rgba(198, 206, 216, 0.9)");
  });

  it("falls back when spacing is empty", () => {
    expect(hmiGridStep(0)).toBe(8);
    expect(hmiCanvasGridPaths(0, 1280, 720).d).toContain("M40 0V720");
  });
});
