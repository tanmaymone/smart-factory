"use client";

import { useEffect, useRef } from "react";
import { fetchLiveRecipeSignals } from "@/lib/recipeApi";
import type { RecipeSignalSummary, RecipeStreamEvent } from "@/lib/recipeStreamTypes";
import type { LiveSignalDto } from "@/lib/recipeTypes";
import { subscribeTelemetryStream } from "@/lib/telemetryStreamHub";

export function mergeLiveSignalPatch(
  current: LiveSignalDto[],
  summaries: RecipeSignalSummary[],
): LiveSignalDto[] {
  const byTag = new Map(current.map((s) => [s.tagCode, s]));
  for (const patch of summaries) {
    const prev = byTag.get(patch.tagCode);
    byTag.set(patch.tagCode, {
      tagCode: patch.tagCode,
      unit: prev?.unit ?? null,
      status: patch.status,
      value: patch.value,
      d1: patch.d1,
      d2: patch.d2,
      r2: patch.r2,
      sampleCount: patch.sampleCount,
      windowSec: patch.windowSec,
      valid: patch.valid,
      lastSampleAt: prev?.lastSampleAt ?? null,
      resetReason: patch.resetReason,
    });
  }
  return [...byTag.values()].sort((a, b) =>
    a.tagCode.localeCompare(b.tagCode, undefined, { sensitivity: "base" }),
  );
}

export type RecipeWorkspaceStreamHandlers = {
  onSignalsLoaded?: (signals: LiveSignalDto[]) => void;
  onSignalPatch?: (summaries: RecipeSignalSummary[]) => void;
  onLiveChanged?: (event: RecipeStreamEvent) => void;
  onCircuitTripped?: (event: RecipeStreamEvent) => void;
  onExecution?: (event: RecipeStreamEvent) => void;
};

export function useRecipeWorkspaceStream(
  siteId: string,
  lineId: string,
  enabled: boolean,
  handlers: RecipeWorkspaceStreamHandlers,
) {
  const handlersRef = useRef(handlers);
  handlersRef.current = handlers;

  useEffect(() => {
    if (!enabled || !siteId || !lineId) return;

    const poll = () => {
      void fetchLiveRecipeSignals(siteId, lineId)
        .then((r) => handlersRef.current.onSignalsLoaded?.(r.signals))
        .catch(() => handlersRef.current.onSignalsLoaded?.([]));
    };
    poll();
    const timer = setInterval(poll, 5000);

    const unsub = subscribeTelemetryStream({
      onRecipeEvent: (event) => {
        if (event.siteId !== siteId || event.lineId !== lineId) return;
        if (event.eventType === "SIGNAL_UPDATE" && event.signals?.length) {
          handlersRef.current.onSignalPatch?.(event.signals);
          return;
        }
        if (event.eventType === "LIVE_CHANGED") {
          handlersRef.current.onLiveChanged?.(event);
          return;
        }
        if (event.eventType === "CIRCUIT_TRIPPED") {
          handlersRef.current.onCircuitTripped?.(event);
          handlersRef.current.onLiveChanged?.(event);
          return;
        }
        if (event.eventType === "INTERVENTION_REQUIRED") {
          return;
        }
        if (event.eventType === "EXECUTION") {
          handlersRef.current.onExecution?.(event);
        }
      },
    });

    return () => {
      clearInterval(timer);
      unsub();
    };
  }, [siteId, lineId, enabled]);
}