import { describe, expect, it } from "vitest";
import { coerceElementFromApi } from "@/lib/hmi/coerceElements";
import type { HmiElementFromApi } from "@/lib/hmi/coerceElements";

const box = {
  id: "a",
  x: 0,
  y: 0,
  width: 64,
  height: 64,
  z: 1,
  click: { type: "NONE" as const },
  rules: [],
};

describe("coerceElementFromApi", () => {
  it("maps legacy equipment symbol keys to RECTANGLE", () => {
    const el: HmiElementFromApi = {
      type: "SYMBOL",
      symbolKey: "VALVE",
      tagCode: null,
      strokeWidth: 2,
      rotationDeg: 0,
      ...box,
    };
    const out = coerceElementFromApi(el);
    expect(out.type === "SYMBOL" ? out.symbolKey : null).toBe("RECTANGLE");
  });

  it("defaults missing pipe arrows to NONE", () => {
    const el = {
      type: "PIPE" as const,
      orientation: "HORIZONTAL" as const,
      flowTagCode: null,
      ...box,
      width: 160,
      height: 16,
    } satisfies HmiElementFromApi;
    const out = coerceElementFromApi(el);
    expect(out.type === "PIPE" ? out.arrows : null).toBe("NONE");
  });

  it("maps legacy vertical pipe to horizontal plus 90deg rotation", () => {
    const el = {
      type: "PIPE" as const,
      orientation: "VERTICAL" as const,
      arrows: "NONE" as const,
      flowTagCode: null,
      strokeWidth: 2,
      rotationDeg: 0,
      ...box,
      width: 16,
      height: 160,
    } satisfies HmiElementFromApi;
    const out = coerceElementFromApi(el);
    expect(out.type === "PIPE" ? out.orientation : null).toBe("HORIZONTAL");
    expect(out.type === "PIPE" ? out.rotationDeg : null).toBe(90);
  });
});