import { clamp } from "@/lib/hmiScale";

const AST_MAX = 4096;

export function clampElementWidth(width: number, canvasWidth: number): number {
  return Math.max(1, Math.min(AST_MAX, Math.min(width, canvasWidth)));
}

export function clampElementHeight(height: number, canvasHeight: number): number {
  return Math.max(1, Math.min(AST_MAX, Math.min(height, canvasHeight)));
}

export function clampElementX(x: number, width: number, canvasWidth: number): number {
  const maxX = Math.max(0, Math.min(AST_MAX, canvasWidth - width));
  return clamp(Math.round(x), 0, maxX);
}

export function clampElementY(y: number, height: number, canvasHeight: number): number {
  const maxY = Math.max(0, Math.min(AST_MAX, canvasHeight - height));
  return clamp(Math.round(y), 0, maxY);
}

export function clampDeltaForBox(
  x: number,
  y: number,
  width: number,
  height: number,
  dx: number,
  dy: number,
  canvasWidth: number,
  canvasHeight: number,
): { dx: number; dy: number } {
  const minDxCanvas = -x;
  const maxDxCanvas = canvasWidth - x - width;
  const minDyCanvas = -y;
  const maxDyCanvas = canvasHeight - y - height;

  let minDx = minDxCanvas;
  let maxDx = maxDxCanvas;
  let minDy = minDyCanvas;
  let maxDy = maxDyCanvas;

  if (minDx > maxDx) {
    minDx = -x;
    maxDx = AST_MAX - x;
  }
  if (minDy > maxDy) {
    minDy = -y;
    maxDy = AST_MAX - y;
  }

  return {
    dx: clamp(dx, minDx, maxDx),
    dy: clamp(dy, minDy, maxDy),
  };
}

export function clampGroupDelta(
  boxes: { x: number; y: number; width: number; height: number }[],
  dx: number,
  dy: number,
  canvasWidth: number,
  canvasHeight: number,
): { dx: number; dy: number } {
  let minDx = -Infinity;
  let maxDx = Infinity;
  let minDy = -Infinity;
  let maxDy = Infinity;

  for (const b of boxes) {
    const c = clampDeltaForBox(b.x, b.y, b.width, b.height, dx, dy, canvasWidth, canvasHeight);
    const boxMinDx = c.dx - dx;
    const boxMaxDx = c.dx - dx;
    void boxMinDx;
    const minDxCanvas = -b.x;
    const maxDxCanvas = canvasWidth - b.x - b.width;
    const minDyCanvas = -b.y;
    const maxDyCanvas = canvasHeight - b.y - b.height;

    let loX = minDxCanvas;
    let hiX = maxDxCanvas;
    let loY = minDyCanvas;
    let hiY = maxDyCanvas;
    if (loX > hiX) {
      loX = -b.x;
      hiX = AST_MAX - b.x;
    }
    if (loY > hiY) {
      loY = -b.y;
      hiY = AST_MAX - b.y;
    }
    minDx = Math.max(minDx, loX);
    maxDx = Math.min(maxDx, hiX);
    minDy = Math.max(minDy, loY);
    maxDy = Math.min(maxDy, hiY);
  }

  if (minDx > maxDx) {
    minDx = Math.max(...boxes.map((b) => -b.x));
    maxDx = Math.min(...boxes.map((b) => AST_MAX - b.x));
  }
  if (minDy > maxDy) {
    minDy = Math.max(...boxes.map((b) => -b.y));
    maxDy = Math.min(...boxes.map((b) => AST_MAX - b.y));
  }

  return { dx: clamp(dx, minDx, maxDx), dy: clamp(dy, minDy, maxDy) };
}

export function placeElementAt(
  x: number,
  y: number,
  width: number,
  height: number,
  canvasWidth: number,
  canvasHeight: number,
): { x: number; y: number; width: number; height: number } {
  const w = clampElementWidth(width, canvasWidth);
  const h = clampElementHeight(height, canvasHeight);
  return {
    x: clampElementX(x, w, canvasWidth),
    y: clampElementY(y, h, canvasHeight),
    width: w,
    height: h,
  };
}