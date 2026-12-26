import { describe, expect, it } from "vitest";
import {
  clampNorm,
  clampRotationDeg,
  clampStrokeWidth,
  triangleVertsOrDefault,
} from "@/lib/hmi/shapeStyle";

describe("shapeStyle", () => {
  it("clamps stroke width into 1–24", () => {
    expect(clampStrokeWidth(0)).toBe(1);
    expect(clampStrokeWidth(48)).toBe(24);
    expect(clampStrokeWidth(undefined)).toBe(2);
  });

  it("normalizes rotation into ±180", () => {
    expect(clampRotationDeg(270)).toBe(-90);
    expect(clampRotationDeg(undefined)).toBe(0);
  });

  it("clamps triangle vertex drag coords", () => {
    expect(clampNorm(1.2)).toBe(1);
    expect(clampNorm(-0.1)).toBe(0);
  });

  it("fills default triangle verts when missing", () => {
    expect(triangleVertsOrDefault(null)).toHaveLength(3);
  });
});