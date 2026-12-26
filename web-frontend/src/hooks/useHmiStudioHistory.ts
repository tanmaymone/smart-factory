"use client";

import { useCallback, useRef, useState } from "react";
import type { HmiDraftEditable } from "@/lib/hmiAst";
import {
  canRedo,
  canUndo,
  createHistoryStack,
  pushHistory,
  redo,
  undo,
  type HmiHistoryStack,
} from "@/lib/hmi/history";

export function useHmiStudioHistory() {
  const stackRef = useRef<HmiHistoryStack>(createHistoryStack(null));
  const [historyTick, setHistoryTick] = useState(0);
  const bump = () => setHistoryTick((n) => n + 1);

  const reset = useCallback((initial: HmiDraftEditable | null) => {
    stackRef.current = createHistoryStack(initial);
    bump();
  }, []);

  const commit = useCallback((snapshot: HmiDraftEditable) => {
    stackRef.current = pushHistory(stackRef.current, snapshot);
    bump();
  }, []);

  const undoHistory = useCallback((): HmiDraftEditable | null => {
    const result = undo(stackRef.current);
    stackRef.current = result.stack;
    bump();
    return result.snapshot;
  }, []);

  const redoHistory = useCallback((): HmiDraftEditable | null => {
    const result = redo(stackRef.current);
    stackRef.current = result.stack;
    bump();
    return result.snapshot;
  }, []);

  return {
    resetHistory: reset,
    commitHistory: commit,
    undoHistory,
    redoHistory,
    historyCanUndo: canUndo(stackRef.current),
    historyCanRedo: canRedo(stackRef.current),
    historyTick,
  };
}