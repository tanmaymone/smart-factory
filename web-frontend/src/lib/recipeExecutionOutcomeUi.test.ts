import { describe, expect, it } from "vitest";
import {
  executionOutcomeLabel,
  executionOutcomeTone,
  isKnownExecutionOutcome,
} from "@/lib/recipeExecutionOutcomeUi";

const ALL_OUTCOMES = [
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
] as const;

describe("recipeExecutionOutcomeUi", () => {
  it("maps every backend outcome to label and tone", () => {
    for (const outcome of ALL_OUTCOMES) {
      expect(isKnownExecutionOutcome(outcome)).toBe(true);
      expect(executionOutcomeLabel(outcome).length).toBeGreaterThan(0);
      expect(executionOutcomeTone(outcome)).toBeTruthy();
    }
  });

  it("highlights intervention and critical tag", () => {
    expect(executionOutcomeTone("INTERVENTION_REQUIRED")).toBe("fault");
    expect(executionOutcomeLabel("BLOCKED_CRITICAL_TAG")).toBe("Critical tag");
    expect(executionOutcomeTone("AUTO_DISPATCHED")).toBe("good");
  });
});