import { describe, expect, it } from "vitest";
import { clampElementX, clampGroupDelta, placeElementAt } from "@/lib/hmi/bounds";
import { createPaletteElement } from "@/lib/hmi/paletteDefaults";
import { clientToCanvas } from "@/lib/hmi/viewport";

describe("SF-M72 hmi geometry", () => {
  it("maps client coords through canvas rect", () => {
    const pt = clientToCanvas(
      { clientX: 150, clientY: 90 },
      { left: 100, top: 50, width: 200, height: 100 },
      1280,
      720,
    );
    expect(pt.x).toBe(320);
    expect(pt.y).toBe(288);
  });

  it("never commits negative x when widget wider than canvas", () => {
    const placed = placeElementAt(10, 5, 160, 16, 64, 64);
    expect(placed.width).toBe(64);
    expect(placed.x).toBeGreaterThanOrEqual(0);
    expect(placed.x).toBeLessThanOrEqual(4096);
  });

  it("clamps group delta when span exceeds canvas width", () => {
    const { dx } = clampGroupDelta(
      [{ x: 0, y: 0, width: 200, height: 20 }],
      -50,
      0,
      64,
      720,
    );
    expect(dx).toBeGreaterThanOrEqual(-0);
    const x = clampElementX(0 + dx, 200, 64);
    expect(x).toBeGreaterThanOrEqual(0);
    expect(x).toBeLessThanOrEqual(4096);
  });

  it("creates PIPE on small canvas with clamped width", () => {
    const el = createPaletteElement("PIPE", 64, 64, 0, 0);
    expect(el?.type).toBe("PIPE");
    expect(el!.width).toBeLessThanOrEqual(64);
    expect(el!.x).toBeGreaterThanOrEqual(0);
  });
});