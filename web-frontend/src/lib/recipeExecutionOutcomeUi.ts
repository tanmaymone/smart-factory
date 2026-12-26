import type { RecipeExecutionOutcome } from "@/lib/recipeTypes";

export type OutcomeBadgeTone = "good" | "warn" | "idle" | "fault";

const KNOWN_OUTCOMES = new Set<string>([
  "MATCHED_DWELL_WAIT",
  "SKIPPED_IN_FLIGHT",
  "SKIPPED_COOLDOWN",
  "BLOCKED_SIGNAL_INVALID",
  "BLOCKED_EDGE_OFFLINE",
  "BLOCKED_STEP_LIMIT",
  "BLOCKED_CRITICAL_TAG",
  "AUTO_DISPATCHED",
  "AUTO_REJECTED_COMMAND",
  "CIRCUIT_TRIPPED",
  "INTERVENTION_REQUIRED",
]);

export function executionOutcomeLabel(outcome: string): string {
  switch (outcome) {
    case "AUTO_DISPATCHED":
      return "Dispatched";
    case "MATCHED_DWELL_WAIT":
      return "Dwell wait";
    case "SKIPPED_IN_FLIGHT":
    case "SKIPPED_COOLDOWN":
      return "Skipped";
    case "BLOCKED_SIGNAL_INVALID":
    case "BLOCKED_EDGE_OFFLINE":
    case "BLOCKED_STEP_LIMIT":
      return "Blocked";
    case "BLOCKED_CRITICAL_TAG":
      return "Critical tag";
    case "AUTO_REJECTED_COMMAND":
      return "Rejected";
    case "CIRCUIT_TRIPPED":
      return "Circuit";
    case "INTERVENTION_REQUIRED":
      return "Intervention";
    default:
      return outcome;
  }
}

export function executionOutcomeTone(outcome: string): OutcomeBadgeTone {
  if (outcome === "AUTO_DISPATCHED") return "good";
  if (outcome === "MATCHED_DWELL_WAIT") return "warn";
  if (outcome === "SKIPPED_IN_FLIGHT" || outcome === "SKIPPED_COOLDOWN") return "idle";
  if (
    outcome === "BLOCKED_SIGNAL_INVALID" ||
    outcome === "BLOCKED_EDGE_OFFLINE" ||
    outcome === "BLOCKED_STEP_LIMIT" ||
    outcome === "BLOCKED_CRITICAL_TAG" ||
    outcome === "AUTO_REJECTED_COMMAND"
  ) {
    return "warn";
  }
  if (outcome === "CIRCUIT_TRIPPED" || outcome === "INTERVENTION_REQUIRED") return "fault";
  return "idle";
}

export function isKnownExecutionOutcome(
  outcome: string,
): outcome is RecipeExecutionOutcome {
  return KNOWN_OUTCOMES.has(outcome);
}