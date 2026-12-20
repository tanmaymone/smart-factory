import type { HelpTermId } from "@/lib/help/glossary";
import type { RecipeExecutionOutcome } from "@/lib/recipeTypes";
import {
  COMMAND_ORIGIN_TYPES,
  COMMAND_STATUSES,
  EDGE_HEALTH_STATUSES,
  type CommandOriginType,
  type CommandStatus,
  type EdgeHealthStatus,
  type StaleReason,
} from "@/lib/types";
import type { ShiftAiStatus, ShiftDeliveryOutcome, ShiftRunStatus } from "@/lib/shiftReportTypes";

const isDev = process.env.NODE_ENV === "development";

function warnUnknown(kind: string, value: string): null {
  if (isDev) {
    console.warn(`[help] unknown ${kind}: ${value}`);
  }
  return null;
}

export function resolveQualityHelpTerm(quality: string): HelpTermId | null {
  switch (quality) {
    case "GOOD":
      return "enum.quality.GOOD";
    case "BAD":
      return "enum.quality.BAD";
    case "UNCERTAIN":
      return "enum.quality.UNCERTAIN";
    default:
      return warnUnknown("quality", quality);
  }
}

export function resolveCommandStatusHelpTerm(status: string): HelpTermId | null {
  if ((COMMAND_STATUSES as readonly string[]).includes(status)) {
    return `enum.command-status.${status}` as HelpTermId;
  }
  if (status === "PENDING_APPROVAL") {
    return "write.pending-approval";
  }
  return warnUnknown("command status", status);
}

export function resolveLifecycleHelpTerm(lifecycle: string): HelpTermId | null {
  switch (lifecycle) {
    case "DRAFT":
    case "VERIFIED":
    case "ACTIVE":
    case "ARCHIVED":
      return `enum.lifecycle.${lifecycle}` as HelpTermId;
    default:
      return warnUnknown("lifecycle", lifecycle);
  }
}

export function resolveProtocolHelpTerm(protocol: string): HelpTermId | null {
  switch (protocol) {
    case "OPC_UA":
    case "S7":
    case "MODBUS_TCP":
    case "BACNET_IP":
      return `enum.protocol.${protocol}` as HelpTermId;
    default:
      return warnUnknown("protocol", protocol);
  }
}

export function resolveStaleReasonHelpTerm(reason: string): HelpTermId | null {
  const known: StaleReason[] = [
    "EDGE_OFFLINE",
    "EDGE_BACKOFF",
    "EDGE_SECURITY_REJECTED",
    "TAG_EXPIRED",
  ];
  if (known.includes(reason as StaleReason)) {
    return `enum.stale-reason.${reason}` as HelpTermId;
  }
  return warnUnknown("stale reason", reason);
}

export function resolveEdgeHealthHelpTerm(status: string): HelpTermId | null {
  if ((EDGE_HEALTH_STATUSES as readonly string[]).includes(status)) {
    return `enum.edge-health.${status}` as HelpTermId;
  }
  return warnUnknown("edge health", status);
}

export function resolveOriginHelpTerm(origin: string): HelpTermId | null {
  if ((COMMAND_ORIGIN_TYPES as readonly string[]).includes(origin)) {
    const map: Record<CommandOriginType, HelpTermId> = {
      OPERATOR: "enum.origin.OPERATOR",
      RECIPE_PROPOSED: "enum.origin.RECIPE_PROPOSED",
      RECIPE_AUTO: "enum.origin.RECIPE_AUTO",
      AI_ASSISTED: "enum.origin.AI_ASSISTED",
    };
    return map[origin as CommandOriginType];
  }
  return warnUnknown("origin", origin);
}

export function resolveEvidenceReviewHelpTerm(verdict: string): HelpTermId | null {
  switch (verdict) {
    case "PENDING":
    case "OK":
    case "NOT_OK":
    case "UNAVAILABLE":
      return `enum.evidence-review.${verdict}` as HelpTermId;
    default:
      return warnUnknown("evidence review", verdict);
  }
}

export function resolveCorrectionStatusHelpTerm(status: string): HelpTermId | null {
  switch (status) {
    case "PENDING":
    case "APPROVED":
    case "REJECTED":
      return `enum.correction.${status}` as HelpTermId;
    default:
      return warnUnknown("correction status", status);
  }
}

export function resolveRecipeOutcomeHelpTerm(
  outcome: RecipeExecutionOutcome | string,
): HelpTermId | null {
  const outcomes: RecipeExecutionOutcome[] = [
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
  ];
  if (outcomes.includes(outcome as RecipeExecutionOutcome)) {
    return `enum.recipe-outcome.${outcome}` as HelpTermId;
  }
  return warnUnknown("recipe outcome", outcome);
}

export function resolveHmiVersionHelpTerm(status: string): HelpTermId | null {
  switch (status) {
    case "DRAFT":
    case "PUBLISHED":
    case "ARCHIVED":
      return `enum.hmi-version.${status}` as HelpTermId;
    default:
      return warnUnknown("hmi version", status);
  }
}

export function resolveShiftRunStatusHelpTerm(status: string): HelpTermId | null {
  const known: ShiftRunStatus[] = ["CLAIMED", "DISPATCHING", "SENT", "FAILED"];
  if (known.includes(status as ShiftRunStatus)) {
    return `enum.shift-run.${status}` as HelpTermId;
  }
  return warnUnknown("shift run status", status);
}

export function resolveShiftAiSummaryStatusHelpTerm(status: string): HelpTermId | null {
  const known: ShiftAiStatus[] = ["PENDING", "SKIPPED", "OK", "UNAVAILABLE", "FAILED"];
  if (known.includes(status as ShiftAiStatus)) {
    return `enum.shift-ai.${status}` as HelpTermId;
  }
  return warnUnknown("shift ai status", status);
}

export function resolveShiftDeliveryStatusHelpTerm(outcome: string): HelpTermId | null {
  const known: ShiftDeliveryOutcome[] = ["SENT", "SMTP_FAILED"];
  if (known.includes(outcome as ShiftDeliveryOutcome)) {
    return `enum.shift-delivery.${outcome}` as HelpTermId;
  }
  return warnUnknown("shift delivery", outcome);
}

export function commandStatusTerm(status: CommandStatus): HelpTermId {
  return `enum.command-status.${status}` as HelpTermId;
}