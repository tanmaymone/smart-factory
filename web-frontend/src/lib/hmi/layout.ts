import { clampGroupDelta } from "@/lib/hmi/bounds";
import type { HmiElement } from "@/lib/hmiTypes";

type Box = Pick<HmiElement, "id" | "x" | "y" | "width" | "height" | "z">;

function patchGeometry(el: HmiElement, patch: Partial<Box>): HmiElement {
  return { ...el, ...patch } as HmiElement;
}

export function alignElements(
  elements: HmiElement[],
  ids: string[],
  mode: "left" | "center" | "right" | "top" | "middle" | "bottom",
): HmiElement[] {
  const selected = elements.filter((e) => ids.includes(e.id));
  if (selected.length < 2) return elements;

  const left = Math.min(...selected.map((e) => e.x));
  const right = Math.max(...selected.map((e) => e.x + e.width));
  const top = Math.min(...selected.map((e) => e.y));
  const bottom = Math.max(...selected.map((e) => e.y + e.height));
  const cx = (left + right) / 2;
  const cy = (top + bottom) / 2;

  return elements.map((el) => {
    if (!ids.includes(el.id)) return el;
    switch (mode) {
      case "left":
        return patchGeometry(el, { x: Math.round(left) });
      case "right":
        return patchGeometry(el, { x: Math.round(right - el.width) });
      case "center":
        return patchGeometry(el, { x: Math.round(cx - el.width / 2) });
      case "top":
        return patchGeometry(el, { y: Math.round(top) });
      case "bottom":
        return patchGeometry(el, { y: Math.round(bottom - el.height) });
      case "middle":
        return patchGeometry(el, { y: Math.round(cy - el.height / 2) });
    }
  });
}

export function distributeElements(
  elements: HmiElement[],
  ids: string[],
  axis: "horizontal" | "vertical",
): HmiElement[] {
  const selected = [...elements.filter((e) => ids.includes(e.id))].sort((a, b) =>
    axis === "horizontal" ? a.x - b.x : a.y - b.y,
  );
  if (selected.length < 3) return elements;

  if (axis === "horizontal") {
    const first = selected[0]!;
    const last = selected[selected.length - 1]!;
    const span = last.x + last.width - first.x;
    const totalWidth = selected.reduce((s, e) => s + e.width, 0);
    const gap = (span - totalWidth) / (selected.length - 1);
    let cursor = first.x;
    const positions = new Map<string, number>();
    for (const el of selected) {
      positions.set(el.id, Math.round(cursor));
      cursor += el.width + gap;
    }
    return elements.map((el) => {
      const x = positions.get(el.id);
      return x == null ? el : patchGeometry(el, { x });
    });
  }

  const first = selected[0]!;
  const last = selected[selected.length - 1]!;
  const span = last.y + last.height - first.y;
  const totalHeight = selected.reduce((s, e) => s + e.height, 0);
  const gap = (span - totalHeight) / (selected.length - 1);
  let cursor = first.y;
  const positions = new Map<string, number>();
  for (const el of selected) {
    positions.set(el.id, Math.round(cursor));
    cursor += el.height + gap;
  }
  return elements.map((el) => {
    const y = positions.get(el.id);
    return y == null ? el : patchGeometry(el, { y });
  });
}

export function matchSize(
  elements: HmiElement[],
  ids: string[],
  anchorId: string,
  mode: "width" | "height" | "both",
): HmiElement[] {
  const anchor = elements.find((e) => e.id === anchorId);
  if (!anchor) return elements;
  return elements.map((el) => {
    if (!ids.includes(el.id) || el.id === anchorId) return el;
    const patch: Partial<Box> = {};
    if (mode === "width" || mode === "both") patch.width = anchor.width;
    if (mode === "height" || mode === "both") patch.height = anchor.height;
    return patchGeometry(el, patch);
  });
}

export function zOrderForward(elements: HmiElement[], ids: string[]): HmiElement[] {
  const sorted = [...elements].sort((a, b) => a.z - b.z || a.id.localeCompare(b.id));
  const idSet = new Set(ids);
  const idx = sorted.findIndex((e) => idSet.has(e.id));
  if (idx < 0 || idx >= sorted.length - 1) return elements;
  const next = sorted[idx + 1]!;
  const a = sorted[idx]!;
  const map = new Map(elements.map((e) => [e.id, e]));
  map.set(a.id, patchGeometry(map.get(a.id)!, { z: next.z }));
  map.set(next.id, patchGeometry(map.get(next.id)!, { z: a.z }));
  return elements.map((e) => map.get(e.id)!);
}

export function zOrderBackward(elements: HmiElement[], ids: string[]): HmiElement[] {
  const sorted = [...elements].sort((a, b) => a.z - b.z || a.id.localeCompare(b.id));
  const idSet = new Set(ids);
  const idx = sorted.findIndex((e) => idSet.has(e.id));
  if (idx <= 0) return elements;
  const prev = sorted[idx - 1]!;
  const cur = sorted[idx]!;
  const map = new Map(elements.map((e) => [e.id, e]));
  map.set(cur.id, patchGeometry(map.get(cur.id)!, { z: prev.z }));
  map.set(prev.id, patchGeometry(map.get(prev.id)!, { z: cur.z }));
  return elements.map((e) => map.get(e.id)!);
}

export function zOrderToFront(elements: HmiElement[], ids: string[]): HmiElement[] {
  const maxZ = Math.max(...elements.map((e) => e.z), 0);
  let z = maxZ;
  const idSet = new Set(ids);
  return elements.map((el) => (idSet.has(el.id) ? patchGeometry(el, { z: ++z }) : el));
}

export function zOrderToBack(elements: HmiElement[], ids: string[]): HmiElement[] {
  const minZ = Math.min(...elements.map((e) => e.z), 0);
  let z = minZ - ids.length;
  const idSet = new Set(ids);
  return elements.map((el) => (idSet.has(el.id) ? patchGeometry(el, { z: z++ }) : el));
}

export function normalizeZOrder(elements: HmiElement[]): HmiElement[] {
  const need = elements.some((e) => e.z < 0 || e.z > 999);
  if (!need) return elements;
  const sorted = [...elements].sort((a, b) => a.z - b.z || a.id.localeCompare(b.id));
  const zById = new Map(sorted.map((el, i) => [el.id, i]));
  return elements.map((el) => patchGeometry(el, { z: zById.get(el.id)! }));
}

export function nudgeElements(
  elements: HmiElement[],
  ids: string[],
  dx: number,
  dy: number,
  canvasWidth: number,
  canvasHeight: number,
): HmiElement[] {
  const boxes = elements.filter((e) => ids.includes(e.id)).map((e) => ({
    x: e.x,
    y: e.y,
    width: e.width,
    height: e.height,
  }));
  const { dx: cdx, dy: cdy } = clampGroupDelta(boxes, dx, dy, canvasWidth, canvasHeight);
  const idSet = new Set(ids);
  return elements.map((el) =>
    idSet.has(el.id) ? patchGeometry(el, { x: el.x + cdx, y: el.y + cdy }) : el,
  );
}