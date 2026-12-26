import { describe, expect, it } from "vitest";
import { resolveGroupMoveDelta, snapPointBounded } from "@/lib/hmi/snap";

describe("hmi snap", () => {
  it("pins grid snap to the right canvas edge instead of snapping past it", () => {
    const snapped = snapPointBounded(1270, 40, 10, 8, 8, true, 1280, 720);
    expect(snapped.x).toBe(1270);
    expect(snapped.y).toBe(40);
  });

  it("keeps move delta stable at the east edge across pointer motion", () => {
    const origin = [{ x: 1250, y: 100, width: 20, height: 16 }];
    const first = resolveGroupMoveDelta(origin, 12, 0, 1280, 720, 8, true, origin[0]!, []);
    const second = resolveGroupMoveDelta(origin, 24, 0, 1280, 720, 8, true, origin[0]!, []);
    expect(first.dx).toBe(10);
    expect(second.dx).toBe(10);
    expect(1250 + first.dx).toBe(1260);
    expect(1250 + second.dx).toBe(1260);
  });
});