import {
  clampRotationDeg,
  clampStrokeWidth,
  isValidTriangleVerts,
  triangleVertsOrDefault,
} from "@/lib/hmi/shapeStyle";
import type { HmiElement, HmiPipeArrows, HmiSymbolKey } from "@/lib/hmiTypes";

/** JSON from the API before normalization (legacy symbol keys, optional pipe fields). */
export type HmiElementFromApi =
  | Exclude<HmiElement, { type: "SYMBOL" } | { type: "PIPE" }>
  | (Omit<Extract<HmiElement, { type: "SYMBOL" }>, "symbolKey"> & { symbolKey: string })
  | (Omit<Extract<HmiElement, { type: "PIPE" }>, "arrows" | "strokeWidth" | "rotationDeg"> & {
      arrows?: HmiPipeArrows;
      strokeWidth?: number;
      rotationDeg?: number;
    });

const SHAPE_SYMBOL_KEYS: HmiSymbolKey[] = ["TRIANGLE", "RECTANGLE", "CIRCLE"];
const LEGACY_EQUIPMENT_SYMBOL_KEYS = new Set([
  "VALVE",
  "PUMP",
  "MOTOR",
  "AGITATOR",
  "HEAT_EXCHANGER",
  "SENSOR",
]);

function isShapeSymbolKey(key: string): key is HmiSymbolKey {
  return (SHAPE_SYMBOL_KEYS as string[]).includes(key);
}

function coerceSymbolKey(key: string): HmiSymbolKey {
  if (isShapeSymbolKey(key)) return key;
  if (LEGACY_EQUIPMENT_SYMBOL_KEYS.has(key)) return "RECTANGLE";
  return key as HmiSymbolKey;
}

function normPipeArrows(value: string | undefined | null): HmiPipeArrows {
  if (value === "ONE" || value === "BOTH") return value;
  return "NONE";
}

/** Normalize elements loaded from the API (legacy symbol keys, missing pipe arrows). */
export function coerceElementFromApi(el: HmiElementFromApi): HmiElement {
  if (el.type === "SYMBOL") {
    const symbolKey = coerceSymbolKey(el.symbolKey);
    const strokeWidth = clampStrokeWidth(el.strokeWidth);
    const rotationDeg = clampRotationDeg(el.rotationDeg);
    const triangleVerts =
      symbolKey === "TRIANGLE" && isValidTriangleVerts(el.triangleVerts)
        ? triangleVertsOrDefault(el.triangleVerts)
        : null;
    return { ...el, symbolKey, strokeWidth, rotationDeg, triangleVerts };
  }
  if (el.type === "PIPE") {
    const legacyVertical = el.orientation === "VERTICAL";
    const rotationDeg = clampRotationDeg(
      legacyVertical ? (el.rotationDeg ?? 0) + 90 : el.rotationDeg,
    );
    return {
      ...el,
      orientation: "HORIZONTAL",
      arrows: normPipeArrows(el.arrows),
      strokeWidth: clampStrokeWidth(el.strokeWidth),
      rotationDeg,
    };
  }
  return el;
}

export function coerceElementsFromApi(elements: HmiElementFromApi[] | null): HmiElement[] {
  if (!elements?.length) return [];
  return elements.map(coerceElementFromApi);
}