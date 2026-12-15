import type {
  RuleExecutionMode,
  RuleExecutionOutcome,
  SignalMetric,
  SignalRole,
} from "@/lib/recipeTypes";

const DEFAULT_MIN_R2 = 0.7;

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
    case "PHASE_ELAPSED_SEC":
      return "phase elapsed";
    case "DELTA_FROM_SETPOINT":
      return "delta from SP";
    default:
      return metric;
  }
}

export function signalRoleLabel(role: SignalRole): string {
  switch (role) {
    case "PV":
      return "Sensor (Read)";
    case "MV":
      return "Control (Write)";
    case "SP":
      return "Target (Setpoint)";
    default:
      return role;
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

export function downgradedOutcomeLabel(): string {
  return "Needs Approval (Auto-Control is Off)";
}

export function signalStabilityLabel(valid: boolean, r2: number | null): string {
  if (!valid || r2 == null) return "Signal Noisy";
  return r2 >= DEFAULT_MIN_R2 ? "Signal Stable" : "Signal Noisy";
}

export type OutcomeGroup = "sent" | "waiting" | "skipped";

export function outcomeGroup(outcome: RuleExecutionOutcome): OutcomeGroup {
  if (outcome === "AUTO_DISPATCHED") return "sent";
  if (
    outcome === "PROPOSAL_CREATED" ||
    outcome === "PROPOSAL_DEDUPLICATED" ||
    outcome === "DOWNGRADED_TO_PROPOSAL"
  ) {
    return "waiting";
  }
  return "skipped";
}

export function outcomeGroupHeading(group: OutcomeGroup): string {
  switch (group) {
    case "sent":
      return "Sent";
    case "waiting":
      return "Waiting for Approval";
    case "skipped":
      return "Skipped for Safety";
  }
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
  outcome: RuleExecutionOutcome,
  detail: string | null,
): string {
  switch (outcome) {
    case "SHADOW_MATCHED":
      return "Test Only — condition matched, no write sent";
    case "ALERT_EMITTED":
      return "Notify Only — alert raised, no write sent";
    case "SKIPPED_IN_FLIGHT":
      return "Waiting for previous write";
    case "BLOCKED_STEP_LIMIT":
      return "Requested jump exceeds step limit";
    case "BLOCKED_RATE_CAP":
      return "Max auto-writes reached";
    case "BLOCKED_CIRCUIT_OPEN":
      return "Paused after 3 failed writes";
    case "BLOCKED_SIGNAL_INVALID":
      if (detail === "edge") return "Plant edge is offline";
      if (detail === "target") return "Could not compute a safe target";
      return "Sensor or tag not ready";
    case "BLOCKED_CRITICAL_TAG":
      return "Blocked: critical tag requires human approval";
    case "AUTO_REJECTED_COMMAND":
      return detail?.trim()
        ? `Write rejected by safety checks, ${detail}`
        : "Write rejected by safety checks";
    case "DOWNGRADED_TO_PROPOSAL":
      return downgradedOutcomeLabel();
    case "PROPOSAL_CREATED":
    case "PROPOSAL_DEDUPLICATED":
      return outcome === "PROPOSAL_CREATED"
        ? "Operator approval requested"
        : "Duplicate approval request suppressed";
    case "AUTO_DISPATCHED":
      return autoDispatchedStatusLine(null);
    default:
      return "Sensor or tag not ready";
  }
}

export function waitingOutcomeLine(outcome: RuleExecutionOutcome): string {
  if (outcome === "DOWNGRADED_TO_PROPOSAL") return downgradedOutcomeLabel();
  if (outcome === "PROPOSAL_CREATED") return "Operator approval requested";
  if (outcome === "PROPOSAL_DEDUPLICATED") return "Duplicate approval request suppressed";
  return executionModeLabel("PROPOSE_COMMAND");
}

export function circuitOpenBannerCopy(): string {
  return "Paused after 3 failed writes — click Resume";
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