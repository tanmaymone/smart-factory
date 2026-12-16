import type { HmiElement } from "@/lib/hmiTypes";

export function hasCanvasLabel(el: HmiElement): boolean {
  return el.type === "ACTION_BUTTON" || el.type === "STATIC_TEXT_BOX";
}

export function applyCanvasLabel(el: HmiElement, value: string): HmiElement {
  if (el.type === "ACTION_BUTTON") return { ...el, label: value };
  if (el.type === "STATIC_TEXT_BOX") return { ...el, text: value };
  return el;
}
