export type HmiAlignMode = "left" | "center" | "right" | "top" | "middle" | "bottom";
export type HmiZMode = "front" | "back" | "fwd" | "bwd";

const ALIGN_LABEL: Record<HmiAlignMode, string> = {
  left: "Left",
  center: "Center",
  right: "Right",
  top: "Top",
  middle: "Middle",
  bottom: "Bottom",
};

const ALIGN_EFFECT: Record<HmiAlignMode, string> = {
  left: "lines up the left edges of all selected widgets.",
  center: "lines up horizontal centers of all selected widgets.",
  right: "lines up the right edges of all selected widgets.",
  top: "lines up the top edges of all selected widgets.",
  middle: "lines up vertical centers of all selected widgets.",
  bottom: "lines up the bottom edges of all selected widgets.",
};

const MULTI_SELECT =
  "Shift+click widgets on the canvas, or drag a box around them, to select more than one.";

export function layoutAlignHint(mode: HmiAlignMode, selectedCount: number): string | null {
  if (selectedCount >= 2) return null;
  const label = ALIGN_LABEL[mode];
  if (selectedCount === 0) {
    return `Select at least two widgets. ${MULTI_SELECT} ${label} ${ALIGN_EFFECT[mode]}`;
  }
  return `Select one more widget. ${label} ${ALIGN_EFFECT[mode]}`;
}

export function layoutDistributeHint(
  axis: "horizontal" | "vertical",
  selectedCount: number,
): string | null {
  if (selectedCount >= 3) return null;
  const label = axis === "horizontal" ? "Dist H" : "Dist V";
  const effect =
    axis === "horizontal"
      ? "keeps the leftmost and rightmost widgets fixed and spaces the others evenly between them."
      : "keeps the topmost and bottommost widgets fixed and spaces the others evenly between them.";
  if (selectedCount === 0) {
    return `Select at least three widgets. ${MULTI_SELECT} ${label} ${effect}`;
  }
  if (selectedCount === 1) {
    return `Select two more widgets. ${label} ${effect}`;
  }
  return `Select one more widget. ${label} ${effect}`;
}

export function layoutMatchHint(selectedCount: number): string | null {
  if (selectedCount >= 2) return null;
  if (selectedCount === 0) {
    return `Select at least two widgets. ${MULTI_SELECT} Match copies the anchor widget’s width and height onto every other selected widget (anchor = last widget you clicked).`;
  }
  return "Select one more widget. Match copies the anchor widget’s size onto the other selection (anchor = last widget you clicked).";
}

export function layoutZHint(mode: HmiZMode, selectedCount: number): string | null {
  if (selectedCount >= 1) return null;
  if (mode === "front") {
    return "Select a widget on the canvas. Front brings it above all other overlapping widgets on this screen.";
  }
  if (mode === "back") {
    return "Select a widget on the canvas. Send to back places it behind every other widget on this screen.";
  }
  if (mode === "fwd") {
    return "Select a widget. Forward moves it one layer in front of the widget directly above it.";
  }
  return "Select a widget. Back moves it one layer behind the widget directly below it.";
}

export const LAYOUT_BUTTON_TITLES = {
  align: {
    left: "Align left edges (needs 2+ selected)",
    center: "Align horizontal centers (needs 2+ selected)",
    right: "Align right edges (needs 2+ selected)",
    top: "Align top edges (needs 2+ selected)",
    middle: "Align vertical centers (needs 2+ selected)",
    bottom: "Align bottom edges (needs 2+ selected)",
  },
  distH: "Distribute horizontally with even gaps (needs 3+ selected; end widgets stay put)",
  distV: "Distribute vertically with even gaps (needs 3+ selected; end widgets stay put)",
  match: "Match width and height to anchor widget (needs 2+ selected)",
  front: "Bring selection to front of stack",
  back: "Send one layer backward in stack",
} as const;