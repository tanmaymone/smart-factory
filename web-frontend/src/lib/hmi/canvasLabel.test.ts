import { describe, expect, it } from "vitest";
import { applyCanvasLabel, hasCanvasLabel } from "@/lib/hmi/canvasLabel";
import type { HmiElement } from "@/lib/hmiTypes";

const button: HmiElement = {
  type: "ACTION_BUTTON",
  id: "b",
  x: 0,
  y: 0,
  width: 10,
  height: 10,
  z: 1,
  click: { type: "NONE" },
  rules: [],
  label: "Write",
};

describe("SF-M72 canvas label", () => {
  it("edits button labels and static text only", () => {
    expect(hasCanvasLabel(button)).toBe(true);
    const labeled = applyCanvasLabel(button, "Start");
    expect(labeled.type === "ACTION_BUTTON" && labeled.label).toBe("Start");
    const text: HmiElement = { ...button, type: "STATIC_TEXT_BOX", text: "Hello" };
    expect(hasCanvasLabel(text)).toBe(true);
    const next = applyCanvasLabel(text, "Tank");
    expect(next.type === "STATIC_TEXT_BOX" && next.text).toBe("Tank");
    const lamp: HmiElement = {
      type: "STATUS_LAMP",
      id: "l",
      x: 0,
      y: 0,
      width: 10,
      height: 10,
      z: 1,
      click: { type: "NONE" },
      rules: [],
      tagCode: "TAG",
      onLabel: "ON",
      offLabel: "OFF",
    };
    expect(hasCanvasLabel(lamp)).toBe(false);
    expect(applyCanvasLabel(lamp, "RUN")).toBe(lamp);
  });
});
