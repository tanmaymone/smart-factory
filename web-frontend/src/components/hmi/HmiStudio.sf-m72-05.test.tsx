// @vitest-environment jsdom
import { describe, expect, it } from "vitest";
import { createPaletteElement } from "@/lib/hmi/paletteDefaults";
import { isHmiDraftDirty } from "@/lib/hmiAst";

describe("SF-M72-05 studio payload", () => {
  it("marks canvas size dirty before save", () => {
    const saved = { canvasWidth: 1280, canvasHeight: 720, elements: [] };
    const local = { canvasWidth: 1920, canvasHeight: 720, elements: [] };
    expect(isHmiDraftDirty(local, saved)).toBe(true);
  });

  it("clamps palette drop geometry on small canvas", () => {
    const el = createPaletteElement("PIPE", 64, 64, 10, 10);
    expect(el!.width).toBeLessThanOrEqual(64);
    expect(el!.x).toBeGreaterThanOrEqual(0);
    expect(el?.type === "PIPE" ? el.arrows : null).toBe("NONE");
  });

  it("creates shape symbols from the Symbols palette", () => {
    const tri = createPaletteElement("TRIANGLE", 1280, 720, 40, 40);
    expect(tri).toMatchObject({ type: "SYMBOL", symbolKey: "TRIANGLE" });
  });
});