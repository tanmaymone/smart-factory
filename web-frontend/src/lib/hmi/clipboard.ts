import { newElementId } from "@/lib/hmiAst";
import { placeElementAt } from "@/lib/hmi/bounds";
import type { HmiElement } from "@/lib/hmiTypes";

export function duplicateElements(
  source: HmiElement[],
  canvasWidth: number,
  canvasHeight: number,
  offsetX = 16,
  offsetY = 16,
): HmiElement[] {
  return source.map((el) => {
    const placed = placeElementAt(
      el.x + offsetX,
      el.y + offsetY,
      el.width,
      el.height,
      canvasWidth,
      canvasHeight,
    );
    return {
      ...structuredClone(el),
      id: newElementId(),
      ...placed,
    };
  });
}

export function pasteClipboard(
  clipboard: HmiElement[],
  canvasWidth: number,
  canvasHeight: number,
): HmiElement[] {
  return duplicateElements(clipboard, canvasWidth, canvasHeight);
}