import { newElementId } from "@/lib/hmiAst";
import { placeElementAt } from "@/lib/hmi/bounds";
import { remapGroupIdsOnDuplicate } from "@/lib/hmi/groups";
import type { HmiElement } from "@/lib/hmiTypes";

export function duplicateElements(
  source: HmiElement[],
  canvasWidth: number,
  canvasHeight: number,
  offsetX = 16,
  offsetY = 16,
): HmiElement[] {
  const groupRemap = remapGroupIdsOnDuplicate(source);
  return source.map((el) => {
    const placed = placeElementAt(
      el.x + offsetX,
      el.y + offsetY,
      el.width,
      el.height,
      canvasWidth,
      canvasHeight,
    );
    const nextGroupId =
      el.groupId != null ? (groupRemap.get(el.groupId) ?? null) : el.groupId ?? null;
    return {
      ...structuredClone(el),
      id: newElementId(),
      groupId: nextGroupId,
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