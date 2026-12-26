import { describe, expect, it } from "vitest";
import {
  clampStaticTextFontSizePx,
  DEFAULT_STATIC_TEXT_FONT_SIZE_PX,
  resolveStaticTextFontSizePx,
  stepStaticTextFontSizePx,
} from "@/lib/hmi/staticTextStyle";

describe("staticTextStyle", () => {
  it("defaults missing font size to 14px", () => {
    expect(resolveStaticTextFontSizePx(null)).toBe(DEFAULT_STATIC_TEXT_FONT_SIZE_PX);
    expect(resolveStaticTextFontSizePx(undefined)).toBe(14);
  });

  it("clamps font size to 12–48", () => {
    expect(clampStaticTextFontSizePx(8)).toBe(12);
    expect(clampStaticTextFontSizePx(64)).toBe(48);
    expect(clampStaticTextFontSizePx(20.6)).toBe(21);
  });

  it("steps font size within bounds", () => {
    expect(stepStaticTextFontSizePx(null, 2)).toBe(16);
    expect(stepStaticTextFontSizePx(12, -1)).toBe(12);
    expect(stepStaticTextFontSizePx(48, 1)).toBe(48);
  });
});