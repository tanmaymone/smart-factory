import type { BatchLiveSignalStatus, ProposalStatus } from "@/lib/recipeTypes";
import type {
  SuggestionDismissalReason,
  SuggestionGuardrailStatus,
  SuggestionStatus,
  SuggestionTriggerType,
} from "@/lib/batchAiTypes";

export type BatchStreamSignalSummary = {
  tagCode: string;
  status: BatchLiveSignalStatus;
  filteredValue: number | null;
  d1Value: number | null;
  d2Value: number | null;
  r2: number | null;
  sampleCount: number;
  windowSec: number;
  valid: boolean;
  resetReason: string | null;
};

export type BatchStreamRuleAlertPayload = {
  recipeRuleId: string;
  ruleKey: string;
  phaseId: string | null;
  severity: string | null;
  message: string | null;
  inputVector: Record<string, unknown> | null;
};

export type BatchStreamProposalPayload = {
  proposalId: string;
  recipeRuleId: string;
  ruleKey: string;
  tagCode: string;
  proposedValue: string;
  status: ProposalStatus;
  expiresAt: string;
  commandId: string | null;
  reviewedBy: string | null;
};

export type BatchStreamAutoCommandPayload = {
  recipeRuleId: string;
  ruleKey: string;
  commandId: string | null;
  tagCode: string;
  targetValue: string;
  commandStatus: string;
};

export type BatchStreamCircuitBreakerPayload = {
  recipeRuleId: string | null;
  ruleKey: string | null;
  lastCommandId: string | null;
  consecutiveFailures: number;
  threshold: number;
  reason: string | null;
};

export type BatchStreamSuggestionPayload = {
  suggestionId: string;
  phaseId: string;
  triggerType: SuggestionTriggerType;
  guardrailStatus: SuggestionGuardrailStatus;
  status: SuggestionStatus;
  expiresAt: string;
  commandId: string | null;
  reviewedBy: string | null;
  dismissalReason: SuggestionDismissalReason | null;
};

type BatchStreamBase = {
  siteId: string;
  lineId: string;
  batchRunId: string;
  capturedAt: string;
};

export type BatchStreamEvent =
  | (BatchStreamBase & { eventType: "SIGNAL_UPDATE"; signals: BatchStreamSignalSummary[] })
  | (BatchStreamBase & { eventType: "RULE_ALERT"; ruleAlert: BatchStreamRuleAlertPayload })
  | (BatchStreamBase & { eventType: "PROPOSAL_CREATED"; proposal: BatchStreamProposalPayload })
  | (BatchStreamBase & { eventType: "PROPOSAL_UPDATED"; proposal: BatchStreamProposalPayload })
  | (BatchStreamBase & {
      eventType: "AUTO_COMMAND_DISPATCHED";
      autoCommand: BatchStreamAutoCommandPayload;
    })
  | (BatchStreamBase & {
      eventType: "AUTO_CIRCUIT_OPEN";
      circuitBreaker: BatchStreamCircuitBreakerPayload;
    })
  | (BatchStreamBase & {
      eventType: "SUGGESTION_CREATED";
      suggestion: BatchStreamSuggestionPayload;
    })
  | (BatchStreamBase & {
      eventType: "SUGGESTION_UPDATED";
      suggestion: BatchStreamSuggestionPayload;
    });

export function parseBatchStreamEvent(data: string): BatchStreamEvent | null {
  try {
    const parsed = JSON.parse(data) as BatchStreamEvent;
    if (
      parsed != null &&
      typeof parsed === "object" &&
      typeof parsed.eventType === "string" &&
      typeof parsed.siteId === "string" &&
      typeof parsed.lineId === "string" &&
      typeof parsed.batchRunId === "string"
    ) {
      return parsed;
    }
  } catch {
    return null;
  }
  return null;
}