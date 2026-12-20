export type RecipeStreamEventType =
  | "LIVE_CHANGED"
  | "EXECUTION"
  | "CIRCUIT_TRIPPED"
  | "INTERVENTION_REQUIRED"
  | "SIGNAL_UPDATE";

export type RecipeSignalSummary = {
  tagCode: string;
  status: string;
  value: number | null;
  d1: number | null;
  d2: number | null;
  r2: number | null;
  sampleCount: number;
  windowSec: number;
  valid: boolean;
  resetReason: string | null;
};

export type RecipeStreamEvent = {
  eventType: RecipeStreamEventType;
  siteId: string;
  lineId: string;
  recipeId: string | null;
  recipeVersionId: string | null;
  live: boolean | null;
  notLiveReason: string | null;
  outcome: string | null;
  commandId: string | null;
  capturedAt: string | null;
  signals: RecipeSignalSummary[] | null;
  recipeCode: string | null;
  detail: string | null;
};

export function parseRecipeStreamEvent(data: string): RecipeStreamEvent | null {
  try {
    const raw = JSON.parse(data) as Partial<RecipeStreamEvent>;
    if (typeof raw.eventType !== "string" || typeof raw.siteId !== "string" || typeof raw.lineId !== "string") {
      return null;
    }
    return raw as RecipeStreamEvent;
  } catch {
    return null;
  }
}