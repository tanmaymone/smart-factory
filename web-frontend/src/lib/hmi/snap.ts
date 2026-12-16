import { clampGroupDelta } from "@/lib/hmi/bounds";
import { clamp } from "@/lib/hmiScale";

export const HMI_GUIDE_THRESHOLD_PX = 6;

export function snapToGrid(value: number, spacing: number, enabled: boolean): number {
  if (!enabled || spacing < 1) return Math.round(value);
  return Math.round(value / spacing) * spacing;
}

export function snapPoint(
  x: number,
  y: number,
  spacing: number,
  gridEnabled: boolean,
): { x: number; y: number } {
  return {
    x: snapToGrid(x, spacing, gridEnabled),
    y: snapToGrid(y, spacing, gridEnabled),
  };
}

/** Grid snap pinned inside the element's reachable canvas box (avoids snap past edges). */
export function snapPointBounded(
  x: number,
  y: number,
  width: number,
  height: number,
  spacing: number,
  gridEnabled: boolean,
  canvasWidth: number,
  canvasHeight: number,
): { x: number; y: number } {
  const maxX = Math.max(0, canvasWidth - width);
  const maxY = Math.max(0, canvasHeight - height);
  if (!gridEnabled || spacing < 1) {
    return { x: clamp(Math.round(x), 0, maxX), y: clamp(Math.round(y), 0, maxY) };
  }
  return {
    x: clamp(snapToGrid(x, spacing, true), 0, maxX),
    y: clamp(snapToGrid(y, spacing, true), 0, maxY),
  };
}

type MoveBox = { x: number; y: number; width: number; height: number };

export function resolveGroupMoveDelta(
  originBoxes: MoveBox[],
  rawDx: number,
  rawDy: number,
  canvasWidth: number,
  canvasHeight: number,
  gridSpacing: number,
  gridEnabled: boolean,
  alignmentMoving: MoveBox | null,
  alignmentOthers: MoveBox[],
): { dx: number; dy: number; guides: GuideLine[] } {
  let dx = rawDx;
  let dy = rawDy;
  let guides: GuideLine[] = [];

  ({ dx, dy } = clampGroupDelta(originBoxes, dx, dy, canvasWidth, canvasHeight));

  if (alignmentMoving) {
    const moving = {
      x: alignmentMoving.x + dx,
      y: alignmentMoving.y + dy,
      width: alignmentMoving.width,
      height: alignmentMoving.height,
    };
    const g = computeAlignmentGuides(moving, alignmentOthers);
    dx += g.snapDx;
    dy += g.snapDy;
    guides = g.guides;
    ({ dx, dy } = clampGroupDelta(originBoxes, dx, dy, canvasWidth, canvasHeight));
  }

  const sample = originBoxes[0];
  if (sample && gridEnabled) {
    const snapped = snapPointBounded(
      sample.x + dx,
      sample.y + dy,
      sample.width,
      sample.height,
      gridSpacing,
      true,
      canvasWidth,
      canvasHeight,
    );
    dx = snapped.x - sample.x;
    dy = snapped.y - sample.y;
    ({ dx, dy } = clampGroupDelta(originBoxes, dx, dy, canvasWidth, canvasHeight));
  }

  return { dx, dy, guides };
}

export type GuideLine = { orientation: "h" | "v"; position: number };

export function computeAlignmentGuides(
  moving: { x: number; y: number; width: number; height: number },
  others: { x: number; y: number; width: number; height: number }[],
  threshold: number = HMI_GUIDE_THRESHOLD_PX,
): { snapDx: number; snapDy: number; guides: GuideLine[] } {
  const mx = moving.x;
  const my = moving.y;
  const mr = mx + moving.width;
  const mb = my + moving.height;
  const mcx = mx + moving.width / 2;
  const mcy = my + moving.height / 2;

  let bestDx = 0;
  let bestDy = 0;
  let bestDistX = threshold + 1;
  let bestDistY = threshold + 1;
  const guides: GuideLine[] = [];

  const targetsX: { pos: number; guide: number }[] = [];
  const targetsY: { pos: number; guide: number }[] = [];

  for (const o of others) {
    const or = o.x + o.width;
    const ob = o.y + o.height;
    const ocx = o.x + o.width / 2;
    const ocy = o.y + o.height / 2;
    targetsX.push(
      { pos: o.x, guide: o.x },
      { pos: or, guide: or },
      { pos: ocx, guide: ocx },
    );
    targetsY.push(
      { pos: o.y, guide: o.y },
      { pos: ob, guide: ob },
      { pos: ocy, guide: ocy },
    );
  }

  const movingX = [mx, mr, mcx];
  const movingY = [my, mb, mcy];

  for (const t of targetsX) {
    for (const mxPos of movingX) {
      const d = t.pos - mxPos;
      if (Math.abs(d) <= threshold && Math.abs(d) < bestDistX) {
        bestDistX = Math.abs(d);
        bestDx = d;
        guides.push({ orientation: "v", position: t.guide });
      }
    }
  }
  for (const t of targetsY) {
    for (const myPos of movingY) {
      const d = t.pos - myPos;
      if (Math.abs(d) <= threshold && Math.abs(d) < bestDistY) {
        bestDistY = Math.abs(d);
        bestDy = d;
        guides.push({ orientation: "h", position: t.guide });
      }
    }
  }

  return { snapDx: bestDx, snapDy: bestDy, guides };
}

export function applyGroupMoveDelta(
  boxes: MoveBox[],
  dx: number,
  dy: number,
  canvasWidth: number,
  canvasHeight: number,
  gridSpacing: number,
  gridEnabled: boolean,
): { dx: number; dy: number } {
  const { dx: rdx, dy: rdy } = resolveGroupMoveDelta(
    boxes,
    dx,
    dy,
    canvasWidth,
    canvasHeight,
    gridSpacing,
    gridEnabled,
    null,
    [],
  );
  return { dx: rdx, dy: rdy };
}

export { clamp };