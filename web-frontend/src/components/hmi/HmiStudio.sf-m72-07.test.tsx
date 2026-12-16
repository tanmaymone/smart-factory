// @vitest-environment jsdom
import { describe, expect, it } from "vitest";
import { stripUndefinedDeep } from "@/lib/hmiAst";
import type { HmiElement } from "@/lib/hmiTypes";

describe("SF-M72-07 AST parity", () => {
  it("serializes SYMBOL, PIPE, MINI_SPARKLINE shapes", () => {
    const elements: HmiElement[] = [
      {
        type: "SYMBOL",
        id: "s1",
        x: 0,
        y: 0,
        width: 64,
        height: 64,
        z: 1,
        click: { type: "NONE" },
        rules: [],
        symbolKey: "TRIANGLE",
        tagCode: null,
        strokeWidth: 2,
        rotationDeg: 0,
        triangleVerts: null,
      },
      {
        type: "PIPE",
        id: "p1",
        x: 0,
        y: 10,
        width: 160,
        height: 16,
        z: 2,
        click: { type: "NONE" },
        rules: [],
        orientation: "HORIZONTAL",
        arrows: "NONE",
        flowTagCode: null,
        strokeWidth: 2,
        rotationDeg: 0,
      },
      {
        type: "MINI_SPARKLINE",
        id: "m1",
        x: 0,
        y: 40,
        width: 160,
        height: 48,
        z: 3,
        click: { type: "OPEN_TAG_TREND", tagCode: "T1" },
        rules: [
          {
            op: "GT",
            tagCode: "T1",
            value: 0,
            valueTo: null,
            effect: { kind: "BLINK", visible: true, color: null },
          },
        ],
        tagCode: "T1",
        windowSec: 120,
      },
    ];
    const body = stripUndefinedDeep({
      expectedRevision: 1,
      canvasWidth: 1280,
      canvasHeight: 720,
      elements,
    });
    expect(body.elements[2].click.type).toBe("OPEN_TAG_TREND");
    expect(body.elements[0]).toMatchObject({ type: "SYMBOL", symbolKey: "TRIANGLE" });
    expect(body.elements[1]).toMatchObject({
      type: "PIPE",
      orientation: "HORIZONTAL",
      arrows: "NONE",
    });
  });
});