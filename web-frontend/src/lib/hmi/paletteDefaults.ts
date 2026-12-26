import { newElementId } from "@/lib/hmiAst";
import { placeElementAt } from "@/lib/hmi/bounds";
import {
  DEFAULT_SHAPE_ROTATION_DEG,
  DEFAULT_SHAPE_STROKE_WIDTH,
} from "@/lib/hmi/shapeStyle";
import type { HmiElement, HmiSymbolKey } from "@/lib/hmiTypes";

const BASE = {
  click: { type: "NONE" as const },
  rules: [] as [],
};

type Factory = (canvasWidth: number, canvasHeight: number, x: number, y: number) => HmiElement;

function symbolFactory(symbolKey: HmiSymbolKey): Factory {
  return (cw, ch, x, y) => {
    const geom = placeElementAt(x, y, 64, 64, cw, ch);
    return {
      type: "SYMBOL",
      id: newElementId(),
      z: 1,
      ...BASE,
      symbolKey,
      tagCode: null,
      strokeWidth: DEFAULT_SHAPE_STROKE_WIDTH,
      rotationDeg: DEFAULT_SHAPE_ROTATION_DEG,
      triangleVerts: symbolKey === "TRIANGLE" ? null : null,
      ...geom,
    };
  };
}

const SHAPE_PALETTE_KEYS = ["TRIANGLE", "RECTANGLE", "CIRCLE", "PIPE"] as const;

const factories: Record<string, Factory> = {
  IO_FIELD: (cw, ch, x, y) => {
    const geom = placeElementAt(x, y, 120, 32, cw, ch);
    return {
      type: "IO_FIELD",
      id: newElementId(),
      z: 1,
      ...BASE,
      tagCode: "TAG",
      fractionDigits: 1,
      showUnit: true,
      ...geom,
    };
  },
  WRITE_FIELD: (cw, ch, x, y) => {
    const geom = placeElementAt(x, y, 120, 32, cw, ch);
    return {
      type: "WRITE_FIELD",
      id: newElementId(),
      z: 1,
      ...BASE,
      tagCode: "TAG",
      fractionDigits: 1,
      showUnit: true,
      ...geom,
    };
  },
  STATIC_TEXT_BOX: (cw, ch, x, y) => {
    const geom = placeElementAt(x, y, 160, 28, cw, ch);
    return {
      type: "STATIC_TEXT_BOX",
      id: newElementId(),
      z: 1,
      ...BASE,
      text: "Label",
      ...geom,
    };
  },
  ACTION_BUTTON: (cw, ch, x, y) => {
    const geom = placeElementAt(x, y, 100, 36, cw, ch);
    return {
      type: "ACTION_BUTTON",
      id: newElementId(),
      z: 2,
      rules: [],
      click: { type: "OPEN_WRITE_MODAL", tagCode: "TAG" },
      label: "Write",
      ...geom,
    };
  },
  STATUS_LAMP: (cw, ch, x, y) => {
    const geom = placeElementAt(x, y, 80, 32, cw, ch);
    return {
      type: "STATUS_LAMP",
      id: newElementId(),
      z: 1,
      ...BASE,
      tagCode: "TAG",
      onLabel: "ON",
      offLabel: "OFF",
      ...geom,
    };
  },
  TANK_LEVEL: (cw, ch, x, y) => {
    const geom = placeElementAt(x, y, 48, 120, cw, ch);
    return {
      type: "TANK_LEVEL",
      id: newElementId(),
      z: 1,
      ...BASE,
      tagCode: "TAG",
      scaleMin: 0,
      scaleMax: 100,
      orientation: "VERTICAL",
      ...geom,
    };
  },
  TRIANGLE: symbolFactory("TRIANGLE"),
  RECTANGLE: symbolFactory("RECTANGLE"),
  CIRCLE: symbolFactory("CIRCLE"),
  PIPE: (cw, ch, x, y) => {
    const geom = placeElementAt(x, y, 160, 16, cw, ch);
    return {
      type: "PIPE",
      id: newElementId(),
      z: 1,
      ...BASE,
      orientation: "HORIZONTAL",
      arrows: "NONE",
      flowTagCode: null,
      strokeWidth: DEFAULT_SHAPE_STROKE_WIDTH,
      rotationDeg: DEFAULT_SHAPE_ROTATION_DEG,
      ...geom,
    };
  },
  MINI_SPARKLINE: (cw, ch, x, y) => {
    const geom = placeElementAt(x, y, 160, 48, cw, ch);
    return {
      type: "MINI_SPARKLINE",
      id: newElementId(),
      z: 1,
      ...BASE,
      tagCode: "TAG",
      windowSec: 60,
      ...geom,
    };
  },
};

export const HMI_SHAPE_PALETTE_TYPES = [...SHAPE_PALETTE_KEYS];

export const HMI_PALETTE_TYPES = Object.keys(factories).filter(
  (k) => !(SHAPE_PALETTE_KEYS as readonly string[]).includes(k),
);

const SHAPE_PALETTE_LABELS: Record<(typeof SHAPE_PALETTE_KEYS)[number], string> = {
  TRIANGLE: "Triangle",
  RECTANGLE: "Rectangle",
  CIRCLE: "Circle",
  PIPE: "Pipe",
};

export function shapePaletteLabel(key: (typeof SHAPE_PALETTE_KEYS)[number]): string {
  return SHAPE_PALETTE_LABELS[key];
}

export function createPaletteElement(
  type: string,
  canvasWidth: number,
  canvasHeight: number,
  x: number,
  y: number,
): HmiElement | null {
  const fn = factories[type];
  if (!fn) return null;
  return fn(canvasWidth, canvasHeight, x, y);
}

export function elementLayerLabel(el: HmiElement): string {
  switch (el.type) {
    case "STATIC_TEXT_BOX":
      return el.text;
    case "ACTION_BUTTON":
      return el.label;
    case "STATUS_LAMP":
      return el.onLabel;
    case "SYMBOL":
      return el.symbolKey;
    case "IO_FIELD":
    case "WRITE_FIELD":
    case "TANK_LEVEL":
    case "MINI_SPARKLINE":
      return el.tagCode;
    case "PIPE":
      return el.flowTagCode ?? "PIPE";
  }
}