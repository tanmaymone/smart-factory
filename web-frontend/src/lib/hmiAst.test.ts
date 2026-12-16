import { describe, expect, it } from "vitest";
import { canonicalizeHmiDraft, isHmiDraftDirty } from "@/lib/hmiAst";
import type { HmiElement } from "@/lib/hmiTypes";

describe("SF-M72 canonicalizeHmiDraft", () => {
  it("treats omitted and null nullable fields as equal", () => {
    const base = { canvasWidth: 1280, canvasHeight: 720, elements: [] as HmiElement[] };
    const local: HmiElement[] = [
      {
        type: "SYMBOL",
        id: "s1",
        x: 0,
        y: 0,
        width: 40,
        height: 40,
        z: 1,
        click: { type: "NONE" },
        rules: [],
        symbolKey: "TRIANGLE",
        tagCode: null,
        strokeWidth: 2,
        rotationDeg: 0,
        triangleVerts: null,
      },
    ];
    const fromServer: HmiElement[] = [
      {
        type: "SYMBOL",
        id: "s1",
        x: 0,
        y: 0,
        width: 40,
        height: 40,
        z: 1,
        click: { type: "NONE" },
        rules: [],
        symbolKey: "TRIANGLE",
        tagCode: null,
        strokeWidth: 2,
        rotationDeg: 0,
        triangleVerts: null,
      },
    ];
    expect(
      isHmiDraftDirty(
        { ...base, elements: local },
        { ...base, elements: fromServer },
      ),
    ).toBe(false);
    expect(canonicalizeHmiDraft({ ...base, elements: local })).toBe(
      canonicalizeHmiDraft({ ...base, elements: fromServer }),
    );
  });

  it("canonicalizes WRITE_FIELD like IO_FIELD", () => {
    const base = { canvasWidth: 1280, canvasHeight: 720, elements: [] as HmiElement[] };
    const el: HmiElement = {
      type: "WRITE_FIELD",
      id: "w1",
      x: 0,
      y: 0,
      width: 120,
      height: 32,
      z: 1,
      click: { type: "NONE" },
      rules: [],
      tagCode: "SP-1",
      fractionDigits: 2,
      showUnit: true,
    };
    const json = canonicalizeHmiDraft({ ...base, elements: [el] });
    expect(json).toContain("WRITE_FIELD");
    expect(json).toContain('"fractionDigits":2');
  });
});