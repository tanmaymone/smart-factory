import {
  clampRotationDeg,
  clampStrokeWidth,
  isValidTriangleVerts,
  triangleVertsOrDefault,
} from "@/lib/hmi/shapeStyle";
import { clampStaticTextFontSizePx } from "@/lib/hmi/staticTextStyle";
import type { HmiAnimEffect, HmiAnimRule, HmiClick, HmiElement } from "@/lib/hmiTypes";

export type HmiDraftEditable = {
  canvasWidth: number;
  canvasHeight: number;
  elements: HmiElement[];
};

function normNullable<T>(value: T | null | undefined): T | null {
  return value === undefined ? null : value;
}

function normClick(click: HmiClick): HmiClick {
  switch (click.type) {
    case "OPEN_WRITE_MODAL":
      return {
        type: "OPEN_WRITE_MODAL",
        tagCode: click.tagCode,
        presetValue: normNullable(click.presetValue),
      };
    default:
      return click;
  }
}

function normEffect(effect: HmiAnimEffect): HmiAnimEffect {
  if (effect.kind === "FILL_COLOR" || effect.kind === "STROKE_COLOR") {
    return { kind: effect.kind, color: effect.color, visible: null };
  }
  return {
    kind: effect.kind,
    visible: effect.visible ?? true,
    color: null,
  };
}

function normRule(rule: HmiAnimRule): HmiAnimRule {
  return {
    op: rule.op,
    tagCode: rule.tagCode,
    value: rule.value,
    valueTo: normNullable(rule.valueTo),
    effect: normEffect(rule.effect),
  };
}

function normElement(el: HmiElement): HmiElement {
  const base = {
    type: el.type,
    id: el.id,
    x: el.x,
    y: el.y,
    width: el.width,
    height: el.height,
    z: el.z,
    click: normClick(el.click),
    rules: (el.rules ?? []).map(normRule),
    groupId: normNullable(el.groupId),
  };
  switch (el.type) {
    case "IO_FIELD":
      return { ...base, type: "IO_FIELD", tagCode: el.tagCode, fractionDigits: el.fractionDigits, showUnit: el.showUnit };
    case "TANK_LEVEL":
      return {
        ...base,
        type: "TANK_LEVEL",
        tagCode: el.tagCode,
        scaleMin: el.scaleMin,
        scaleMax: el.scaleMax,
        orientation: el.orientation,
      };
    case "SYMBOL":
      return {
        ...base,
        type: "SYMBOL",
        symbolKey: el.symbolKey,
        tagCode: normNullable(el.tagCode),
        strokeWidth: clampStrokeWidth(el.strokeWidth),
        rotationDeg: clampRotationDeg(el.rotationDeg),
        triangleVerts:
          el.symbolKey === "TRIANGLE" && isValidTriangleVerts(el.triangleVerts)
            ? triangleVertsOrDefault(el.triangleVerts)
            : null,
      };
    case "PIPE":
      return {
        ...base,
        type: "PIPE",
        orientation: "HORIZONTAL",
        arrows: el.arrows ?? "NONE",
        flowTagCode: normNullable(el.flowTagCode),
        strokeWidth: clampStrokeWidth(el.strokeWidth),
        rotationDeg: clampRotationDeg(el.rotationDeg),
      };
    case "STATUS_LAMP":
      return {
        ...base,
        type: "STATUS_LAMP",
        tagCode: el.tagCode,
        onLabel: el.onLabel,
        offLabel: el.offLabel,
      };
    case "ACTION_BUTTON":
      return { ...base, type: "ACTION_BUTTON", label: el.label };
    case "MINI_SPARKLINE":
      return { ...base, type: "MINI_SPARKLINE", tagCode: el.tagCode, windowSec: el.windowSec };
    case "STATIC_TEXT_BOX":
      return {
        ...base,
        type: "STATIC_TEXT_BOX",
        text: el.text,
        fontSizePx:
          el.fontSizePx == null ? null : clampStaticTextFontSizePx(el.fontSizePx),
      };
    case "WRITE_FIELD":
      return {
        ...base,
        type: "WRITE_FIELD",
        tagCode: el.tagCode,
        fractionDigits: el.fractionDigits,
        showUnit: el.showUnit,
      };
  }
}

/** Stable JSON for dirty comparison only — does not mutate outgoing PUT bodies. */
export function canonicalizeHmiDraft(draft: HmiDraftEditable): string {
  const normalized = {
    canvasWidth: draft.canvasWidth,
    canvasHeight: draft.canvasHeight,
    elements: draft.elements.map(normElement),
  };
  return JSON.stringify(normalized);
}

export function isHmiDraftDirty(
  current: HmiDraftEditable,
  savedSnapshot: HmiDraftEditable,
): boolean {
  return canonicalizeHmiDraft(current) !== canonicalizeHmiDraft(savedSnapshot);
}

/** Strip undefined optional keys for Jackson FAIL_ON_UNKNOWN_PROPERTIES. */
export function stripUndefinedDeep<T>(value: T): T {
  if (value === undefined) {
    return value;
  }
  if (Array.isArray(value)) {
    return value.map((item) => stripUndefinedDeep(item)) as T;
  }
  if (value != null && typeof value === "object") {
    const out: Record<string, unknown> = {};
    for (const [key, val] of Object.entries(value)) {
      if (val === undefined) continue;
      out[key] = stripUndefinedDeep(val);
    }
    return out as T;
  }
  return value;
}

export function numericSampleValue(value: unknown): number | null {
  if (typeof value === "number" && Number.isFinite(value)) return value;
  if (typeof value === "boolean") return value ? 1 : 0;
  if (typeof value === "string" && value.trim() !== "") {
    const n = Number(value);
    return Number.isFinite(n) ? n : null;
  }
  return null;
}

export function compareRule(
  op: HmiAnimRule["op"],
  sample: number,
  value: number,
  valueTo: number | null | undefined,
): boolean {
  switch (op) {
    case "EQ":
      return sample === value;
    case "NEQ":
      return sample !== value;
    case "GT":
      return sample > value;
    case "GTE":
      return sample >= value;
    case "LT":
      return sample < value;
    case "LTE":
      return sample <= value;
    case "BETWEEN":
      return valueTo != null && sample >= value && sample <= valueTo;
    case "OUTSIDE":
      return valueTo != null && (sample < value || sample > valueTo);
    default:
      return false;
  }
}

export function newElementId(): string {
  return `el_${Math.random().toString(36).slice(2, 10)}`;
}