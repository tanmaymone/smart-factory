"use client";

import { useEffect } from "react";
import { useSearchParams } from "next/navigation";
import { ConsoleToast, useConsoleToast } from "@/components/ConsoleToast";
import { subscribeTelemetryStream } from "@/lib/telemetryStreamHub";
import type { RecipeStreamEvent } from "@/lib/recipeStreamTypes";

function interventionMessage(event: RecipeStreamEvent): string {
  const code = event.recipeCode?.trim() || "Recipe";
  const reason = event.detail?.trim() || event.notLiveReason?.trim();
  const tail = reason ? ` (${reason})` : "";
  return `${code} is triggered but cannot act${tail}. Operator intervention needed.`;
}

export function RecipeInterventionToast() {
  const searchParams = useSearchParams();
  const siteId = searchParams.get("siteId")?.trim() ?? "";
  const lineId = searchParams.get("lineId")?.trim() ?? "";
  const { toast, show, dismiss } = useConsoleToast(12_000);

  useEffect(() => {
    if (!siteId || !lineId) return;
    return subscribeTelemetryStream({
      onRecipeEvent: (event) => {
        if (event.eventType !== "INTERVENTION_REQUIRED") return;
        if (event.siteId !== siteId || event.lineId !== lineId) return;
        show(interventionMessage(event), "error");
      },
    });
  }, [siteId, lineId, show]);

  if (!toast) return null;
  return (
    <ConsoleToast
      message={toast.message}
      variant={toast.variant}
      onDismiss={dismiss}
      testId="recipe-intervention-toast"
    />
  );
}