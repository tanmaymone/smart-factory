import type { HmiDraftEditable } from "@/lib/hmiAst";

const MAX_HISTORY = 50;

export type HmiHistoryStack = {
  entries: HmiDraftEditable[];
  index: number;
};

export function createHistoryStack(initial: HmiDraftEditable | null): HmiHistoryStack {
  if (!initial) return { entries: [], index: -1 };
  return { entries: [cloneDraft(initial)], index: 0 };
}

function cloneDraft(d: HmiDraftEditable): HmiDraftEditable {
  return {
    canvasWidth: d.canvasWidth,
    canvasHeight: d.canvasHeight,
    elements: structuredClone(d.elements),
  };
}

export function pushHistory(stack: HmiHistoryStack, next: HmiDraftEditable): HmiHistoryStack {
  const trimmed = stack.entries.slice(0, stack.index + 1);
  const entries = [...trimmed, cloneDraft(next)];
  const overflow = entries.length - MAX_HISTORY;
  const sliceStart = overflow > 0 ? overflow : 0;
  const sliced = entries.slice(sliceStart);
  return { entries: sliced, index: sliced.length - 1 };
}

export function canUndo(stack: HmiHistoryStack): boolean {
  return stack.index > 0;
}

export function canRedo(stack: HmiHistoryStack): boolean {
  return stack.index >= 0 && stack.index < stack.entries.length - 1;
}

export function undo(stack: HmiHistoryStack): { stack: HmiHistoryStack; snapshot: HmiDraftEditable | null } {
  if (!canUndo(stack)) return { stack, snapshot: null };
  const index = stack.index - 1;
  return {
    stack: { ...stack, index },
    snapshot: cloneDraft(stack.entries[index]!),
  };
}

export function redo(stack: HmiHistoryStack): { stack: HmiHistoryStack; snapshot: HmiDraftEditable | null } {
  if (!canRedo(stack)) return { stack, snapshot: null };
  const index = stack.index + 1;
  return {
    stack: { ...stack, index },
    snapshot: cloneDraft(stack.entries[index]!),
  };
}