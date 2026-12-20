import { describe, expect, it } from "vitest";
import {
  autoDispatchedStatusLine,
  circuitOpenBannerCopy,
  executionModeLabel,
  outcomeGroup,
  outcomeGroupHeading,
  signalMetricLabel,
  signalStabilityLabel,
  recipeDraftSavedNextStep,
  recipeTriggerSuccessToast,
  skippedOutcomeLine,
  type RuleExecutionMode,
} from "@/lib/recipePlainLanguage";
import type { RecipeExecutionOutcome, SignalMetric } from "@/lib/recipeTypes";

describe("SF-M69 recipePlainLanguage", () => {
  it("formats successful live trigger toast", () => {
    expect(recipeTriggerSuccessToast("STEAM-PRESS")).toContain("STEAM-PRESS");
    expect(recipeTriggerSuccessToast("STEAM-PRESS")).toContain("triggered");
    expect(recipeTriggerSuccessToast("  ")).toContain("Recipe triggered");
  });

  it("draft saved next-step copy", () => {
    expect(recipeDraftSavedNextStep({ canApprove: true, selfApproval: false })).toContain(
      "Approve",
    );
    expect(recipeDraftSavedNextStep({ canApprove: true, selfApproval: true })).toContain(
      "different approver",
    );
    expect(recipeDraftSavedNextStep({ canApprove: false, selfApproval: false })).toContain(
      "ask an approver",
    );
  });

  it("maps execution modes", () => {
    const modes: RuleExecutionMode[] = ["SHADOW", "ALERT", "PROPOSE_COMMAND", "AUTO_COMMAND"];
    expect(modes.map(executionModeLabel)).toEqual([
      "Test Only",
      "Notify Only",
      "Ask Before Writing",
      "Auto-Control",
    ]);
  });

  it("maps metrics", () => {
    const metrics: SignalMetric[] = ["VALUE", "D1", "D2"];
    expect(metrics.map(signalMetricLabel)).toEqual(["reading", "Rate of Change", "Acceleration"]);
  });

  it("classifies signal stability at 0.70 boundary", () => {
    expect(signalStabilityLabel(true, 0.69)).toBe("Signal Noisy");
    expect(signalStabilityLabel(true, 0.7)).toBe("Signal Stable");
  });

  it("groups simplified recipe outcomes", () => {
    const outcomes: RecipeExecutionOutcome[] = [
      "AUTO_DISPATCHED",
      "MATCHED_DWELL_WAIT",
      "SKIPPED_IN_FLIGHT",
      "SKIPPED_COOLDOWN",
      "BLOCKED_SIGNAL_INVALID",
      "BLOCKED_EDGE_OFFLINE",
      "BLOCKED_STEP_LIMIT",
      "BLOCKED_CRITICAL_TAG",
      "AUTO_REJECTED_COMMAND",
      "CIRCUIT_TRIPPED",
    ];
    const groups = outcomes.map(outcomeGroup);
    expect(groups.filter((g) => g === "sent").length).toBe(1);
    expect(groups.filter((g) => g === "waiting").length).toBe(1);
    expect(groups.filter((g) => g === "skipped").length).toBe(8);
    expect(outcomeGroupHeading("sent")).toBe("Sent");
    expect(circuitOpenBannerCopy()).toContain("Resume");
  });

  it("maps AUTO_DISPATCHED command statuses", () => {
    expect(autoDispatchedStatusLine("ACKED")).toContain("confirmed");
    expect(autoDispatchedStatusLine("FAILED_EDGE")).toContain("plant edge");
    expect(autoDispatchedStatusLine("TIMEOUT")).toContain("timeout");
    expect(autoDispatchedStatusLine("VALIDATED_DISPATCHED")).toContain("waiting");
    expect(autoDispatchedStatusLine(null)).toContain("unavailable");
  });

  it("maps skipped BLOCKED_SIGNAL_INVALID detail", () => {
    expect(skippedOutcomeLine("BLOCKED_SIGNAL_INVALID", "edge")).toContain("offline");
    expect(skippedOutcomeLine("BLOCKED_SIGNAL_INVALID", "target")).toContain("safe target");
  });

  it("maps BLOCKED_CRITICAL_TAG", () => {
    expect(skippedOutcomeLine("BLOCKED_CRITICAL_TAG", null)).toContain("human approval");
  });
});