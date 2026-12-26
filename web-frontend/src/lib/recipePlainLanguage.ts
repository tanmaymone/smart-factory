import type { RecipeExecutionOutcome, SignalMetric } from "@/lib/recipeTypes";

const DEFAULT_MIN_R2 = 0.7;

export type RuleExecutionMode = "SHADOW" | "ALERT" | "PROPOSE_COMMAND" | "AUTO_COMMAND";

export function executionModeLabel(mode: RuleExecutionMode): string {
  switch (mode) {
    case "SHADOW":
      return "Test Only";
    case "ALERT":
      return "Notify Only";
    case "PROPOSE_COMMAND":
      return "Ask Before Writing";
    case "AUTO_COMMAND":
      return "Auto-Control";
    default:
      return mode;
  }
}

export function signalMetricLabel(metric: SignalMetric): string {
  switch (metric) {
    case "VALUE":
      return "reading";
    case "D1":
      return "Rate of Change";
    case "D2":
      return "Acceleration";
    default:
      return metric;
  }
}

export function dwellLabel(seconds: number): string {
  return `Must stay true for ${seconds} s`;
}

export function cooldownLabel(seconds: number): string {
  return `Wait before repeating (${seconds} s)`;
}

export function maxDeltaLabel(value: number): string {
  return `Max change per write (${value})`;
}

export function maxAutoHourLabel(value: number): string {
  return `Max auto-writes per hour (${value})`;
}

export function maxAutoBatchLabel(value: number): string {
  return `Max auto-writes per batch (${value})`;
}

export function signalStabilityLabel(valid: boolean, r2: number | null): string {
  if (!valid || r2 == null) return "Signal Noisy";
  return r2 >= DEFAULT_MIN_R2 ? "Signal Stable" : "Signal Noisy";
}

export type OutcomeGroup = "sent" | "waiting" | "skipped";

export function outcomeGroup(outcome: RecipeExecutionOutcome): OutcomeGroup {
  if (outcome === "AUTO_DISPATCHED") return "sent";
  if (outcome === "MATCHED_DWELL_WAIT") return "waiting";
  return "skipped";
}

export function outcomeGroupHeading(group: OutcomeGroup): string {
  switch (group) {
    case "sent":
      return "Sent";
    case "waiting":
      return "Waiting";
    case "skipped":
      return "Skipped for Safety";
  }
}

export function recipeTriggerSuccessToast(recipeCode: string): string {
  const code = recipeCode.trim() || "Recipe";
  return `${code} triggered — ${autoDispatchedStatusLine(null)}`;
}

export function autoDispatchedStatusLine(
  commandStatus: string | null | undefined,
  commandRejectionReason?: string | null,
): string {
  switch (commandStatus) {
    case "ACKED":
      return "Write sent and confirmed by the PLC.";
    case "FAILED_EDGE":
      return commandRejectionReason?.trim()
        ? `Write failed at the plant edge. ${commandRejectionReason}`
        : "Write failed at the plant edge.";
    case "TIMEOUT":
      return "No PLC confirmation received before timeout.";
    case "VALIDATED_DISPATCHED":
      return "Write sent, waiting for PLC confirmation.";
    default:
      return "Write sent — status unavailable (check Audit log).";
  }
}

export function skippedOutcomeLine(
  outcome: RecipeExecutionOutcome,
  detail: string | null,
): string {
  switch (outcome) {
    case "MATCHED_DWELL_WAIT":
      return "Condition met — waiting for dwell";
    case "SKIPPED_IN_FLIGHT":
      return "Waiting for previous write";
    case "SKIPPED_COOLDOWN":
      return "Cooldown active";
    case "BLOCKED_STEP_LIMIT":
      return "Requested jump exceeds step limit";
    case "BLOCKED_EDGE_OFFLINE":
      return "Plant edge is offline";
    case "BLOCKED_SIGNAL_INVALID":
      if (detail === "edge") return "Plant edge is offline";
      if (detail === "target") return "Could not compute a safe target";
      return detail?.trim() || "Sensor or tag not ready";
    case "BLOCKED_CRITICAL_TAG":
      return "Blocked: critical tag requires human approval";
    case "AUTO_REJECTED_COMMAND":
      return detail?.trim()
        ? `Write rejected by safety checks, ${detail}`
        : "Write rejected by safety checks";
    case "CIRCUIT_TRIPPED":
      return "Paused after repeated failed writes";
    case "INTERVENTION_REQUIRED":
      return detail?.trim()
        ? `Triggered but cannot act — ${detail.trim()}`
        : "Triggered but cannot act — operator intervention needed";
    case "AUTO_DISPATCHED":
      return autoDispatchedStatusLine(null);
    default:
      return "Sensor or tag not ready";
  }
}

export function waitingOutcomeLine(outcome: RecipeExecutionOutcome): string {
  if (outcome === "MATCHED_DWELL_WAIT") {
    return "Condition met — waiting for dwell";
  }
  return executionModeLabel("PROPOSE_COMMAND");
}

export function circuitOpenBannerCopy(): string {
  return "Paused after 3 failed writes — click Resume";
}

export function recipeDraftSavedNextStep(input: {
  canApprove: boolean;
  selfApproval: boolean;
}): string {
  if (input.canApprove && !input.selfApproval) {
    return "Draft saved. Next: click Approve when the rule is ready.";
  }
  if (input.selfApproval) {
    return "Draft saved. Next: a different approver must approve before go-live.";
  }
  return "Draft saved. Next: ask an approver to review and approve.";
}

export function promoteSafetySummaryLines(input: {
  maxDeltaPerCommand: number | null;
  maxAutoCommandsPerHour: number | null;
  maxAutoCommandsPerBatch: number | null;
  cooldownSeconds: number;
}): string[] {
  const lines: string[] = [];
  if (input.maxDeltaPerCommand != null) {
    lines.push(maxDeltaLabel(input.maxDeltaPerCommand));
  }
  if (input.maxAutoCommandsPerHour != null) {
    lines.push(maxAutoHourLabel(input.maxAutoCommandsPerHour));
  }
  if (input.maxAutoCommandsPerBatch != null) {
    lines.push(maxAutoBatchLabel(input.maxAutoCommandsPerBatch));
  }
  lines.push(cooldownLabel(input.cooldownSeconds));
  lines.push("A different admin must approve this draft.");
  return lines;
}