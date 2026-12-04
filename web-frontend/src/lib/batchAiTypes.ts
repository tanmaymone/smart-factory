export type PhaseSummaryStatus = "IN_PROGRESS" | "FINALIZED";
export type SuggestionTriggerType = "ON_DEMAND" | "DRIFT_EVENT" | "RULE_ALERT";
export type ActionGuardrailStatus = "PASSED" | "BLOCKED_BY_GUARDRAIL";
export type SuggestionGuardrailStatus = "PASSED" | "PARTIAL_BLOCKED" | "BLOCKED_BY_GUARDRAIL" | "DIAGNOSTIC_ONLY";
export type SuggestionStatus = "PENDING" | "ACCEPTED" | "MODIFIED_ACCEPTED" | "REJECTED" | "EXPIRED";
export type SuggestionDismissalReason = "NOT_APPLICABLE" | "ALREADY_HANDLED" | "INCORRECT_DIAGNOSIS" | "SAFETY_CONCERN";
export type MetricVarianceStatus = "OK" | "ZERO_VARIANCE" | "NO_ENVELOPE" | "NO_LIVE_METRIC" | "SUPPRESSED";

export type QuantileBandDto = {
  sampleCount: number;
  p10: number | null;
  p50: number | null;
  p90: number | null;
  mean: number | null;
  stdDev: number | null;
};
export type TagEnvelopeDto = {
  tagCode: string;
  unit: string | null;
  value: QuantileBandDto | null;
  valueMin: QuantileBandDto | null;
  valueMax: QuantileBandDto | null;
  d1: QuantileBandDto | null;
  d2: QuantileBandDto | null;
  peakAbsD1: QuantileBandDto | null;
  peakAbsD2: QuantileBandDto | null;
  timeAtTargetRatio: QuantileBandDto | null;
  overshoot: QuantileBandDto | null;
  commandInterventions: QuantileBandDto | null;
};
export type PhaseEnvelopeDto = {
  phaseId: string;
  phaseCode: string;
  sequenceOrder: number;
  durationSec: QuantileBandDto | null;
  commandInterventionsTotal: QuantileBandDto | null;
  tags: Record<string, TagEnvelopeDto>;
};
export type GoldenEnvelopesDto = {
  schemaVersion: number;
  sourceBatchCount: number;
  phases: PhaseEnvelopeDto[];
};
export type GoldenBatchProfileResponse = {
  id: string;
  recipeVersionId: string;
  name: string;
  notes: string | null;
  sourceBatchIds: string[];
  envelopes: GoldenEnvelopesDto;
  approvedBy: string | null;
  approvedAt: string | null;
  active: boolean;
  updatedBy: string;
  updatedAt: string;
};
export type MetricDriftDto = {
  liveValue: number | null;
  p10: number | null;
  p50: number | null;
  p90: number | null;
  deltaFromMedian: number | null;
  zScore: number | null;
  outsideEnvelope: boolean | null;
  varianceStatus: MetricVarianceStatus | string;
};
export type TagDriftDto = {
  tagCode: string;
  unit: string | null;
  activeInRegistry: boolean;
  latestQuality: string | null;
  tagAgeMs: number | null;
  stale: boolean;
  staleReason: string | null;
  signalStatus: string | null;
  signalValid: boolean;
  signalSampleCount: number;
  signalMinSamplesRequired: number;
  signalR2: number | null;
  signalResetReason: string | null;
  driftStatus: "COMPUTED" | "SUPPRESSED" | string;
  suppressedReason: string | null;
  value: MetricDriftDto | null;
  d1: MetricDriftDto | null;
  d2: MetricDriftDto | null;
};
export type BatchDriftSnapshotResponse = {
  batchRunId: string;
  siteId: string;
  lineId: string;
  recipeVersionId: string;
  batchStatus: string;
  goldenProfileId: string;
  goldenProfileName: string;
  currentPhaseId: string;
  currentPhaseCode: string;
  currentPhaseSequenceOrder: number;
  phaseElapsedSec: number;
  expectedDurationSec: number | null;
  phaseProgressRatio: number | null;
  durationDrift: MetricDriftDto | null;
  edgeHealthStatus: string;
  edgeStale: boolean;
  driftReliable: boolean;
  suppressedReason: string | null;
  evaluatedAt: string;
  tags: TagDriftDto[];
};

export type GenerateSuggestionRequest = {
  triggerType?: SuggestionTriggerType;
  diagnosticOnly?: boolean;
  operatorPrompt?: string | null;
};
export type DismissSuggestionRequest = {
  reason: SuggestionDismissalReason;
  reviewNote?: string | null;
};
export type ProposedActionDto = {
  actionIndex: number;
  tagCode: string;
  proposedValue: unknown;
  currentValue: number | null;
  unit: string | null;
  rationale: string;
  expectedEffect: string | null;
  guardrailStatus: ActionGuardrailStatus;
  guardrailFailureCodes: string[];
  guardrailFailureDetails: string[];
};
export type AiBatchSuggestionResponse = {
  id: string;
  batchRunId: string;
  phaseId: string;
  siteId: string;
  lineId: string;
  triggerType: SuggestionTriggerType;
  modelId: string;
  promptVersion: string;
  diagnosticOnly: boolean;
  summaryText: string;
  confidenceScore: number | null;
  evidenceCited: string[];
  proposedActions: ProposedActionDto[];
  guardrailStatus: SuggestionGuardrailStatus;
  status: SuggestionStatus;
  expiresAt: string;
  createdAt: string;
  commandId: string | null;
  reviewedBy: string | null;
  reviewedAt: string | null;
  dismissalReason: SuggestionDismissalReason | null;
  reviewNote: string | null;
};
export type AiBatchSuggestionPageResponse = {
  items: AiBatchSuggestionResponse[];
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
};
export type MissingMetadataItem = {
  category: "LINE_PROCESS_PROFILE" | "TAG_PROCESS_SEMANTICS" | "TAG_CONTROL_EFFECTS" | string;
  target: string;
  message: string;
};
export type BatchAiErrorResponse = {
  code: string;
  message: string;
  fieldErrors: { field: string; message: string }[];
  details?: {
    missingMetadata?: MissingMetadataItem[];
    diagnosticOnlySupported?: boolean;
  } & Record<string, unknown>;
};
