export type SignalRole = "PV" | "MV" | "SP" | "DISTURBANCE" | "UTILITY";
export type ControlDirection = "DIRECT" | "INVERSE";
export type RecipeVersionStatus = "DRAFT" | "APPROVED" | "ARCHIVED";
export type BatchRunStatus = "PLANNED" | "RUNNING" | "PAUSED" | "COMPLETED" | "ABORTED";
export type PhaseTransitionSource = "MANUAL" | "RULE";
export type BatchLiveSignalStatus = "VALID" | "WARMING_UP" | "RESET" | "STALE" | "REPLAY" | "UNAVAILABLE";
export type RuleExecutionMode = "SHADOW" | "ALERT" | "PROPOSE_COMMAND" | "AUTO_COMMAND";
export type SignalMetric = "VALUE" | "D1" | "D2" | "PHASE_ELAPSED_SEC" | "DELTA_FROM_SETPOINT";
export type ComparisonOperator = "GT" | "GTE" | "LT" | "LTE" | "BETWEEN" | "OUTSIDE";
export type TargetCalculationMode = "ABSOLUTE" | "DELTA_FROM_LIVE" | "OFFSET_FROM_SETPOINT";
export type ProposalStatus = "PENDING" | "ACCEPTED" | "MODIFIED_ACCEPTED" | "REJECTED" | "EXPIRED";
export type RuleExecutionOutcome =
  | "SHADOW_MATCHED" | "ALERT_EMITTED" | "PROPOSAL_CREATED" | "PROPOSAL_DEDUPLICATED"
  | "DOWNGRADED_TO_PROPOSAL" | "BLOCKED_CIRCUIT_OPEN" | "BLOCKED_SIGNAL_INVALID"
  | "SKIPPED_IN_FLIGHT" | "BLOCKED_STEP_LIMIT" | "BLOCKED_RATE_CAP"
  | "BLOCKED_CRITICAL_TAG"
  | "AUTO_DISPATCHED" | "AUTO_REJECTED_COMMAND";

// Process Context
export type LineProcessProfileUpsertRequest = {
  processType: string;
  unitOperations: string | null;
  utilitiesSummary: string | null;
  vesselConstraints: string | null;
  safetyNotes: string | null;
};
export type LineProcessProfileResponse = LineProcessProfileUpsertRequest & {
  siteId: string;
  lineId: string;
  ownerActorId: string;
  updatedAt: string;
};
export type ControlEffectDto = {
  targetTagCode: string;
  direction: ControlDirection;
  deadTimeSec: number | null;
  gainNote: string | null;
};
export type TagProcessSemanticsUpsertRequest = {
  equipmentId: string | null;
  equipmentLabel: string | null;
  signalRole: SignalRole;
  controlEffects: ControlEffectDto[];
  operatingNotes: string | null;
};
export type TagProcessSemanticsResponse = {
  tagId: string;
  siteId: string;
  lineId: string;
  tagCode: string;
  equipmentId: string | null;
  equipmentBusinessId: string | null;
  signalRole: SignalRole;
  equipmentLabel: string | null;
  controlEffects: ControlEffectDto[];
  operatingNotes: string | null;
  ownerActorId: string;
  updatedAt: string;
};
export type TagSemanticsImportRowError = { field: string; code: string; message: string };
export type TagSemanticsImportOutcome = "CREATED" | "UPDATED" | "FAILED";
export type TagSemanticsImportRowResult = {
  index: number;
  sourceLine: number | null;
  tagCode: string | null;
  outcome: TagSemanticsImportOutcome;
  tagId: string | null;
  errors: TagSemanticsImportRowError[];
};
export type TagSemanticsImportResponse = {
  received: number;
  created: number;
  updated: number;
  failed: number;
  rows: TagSemanticsImportRowResult[];
};

// Recipes, Versions & Phases
export type CqaDto = {
  metric: string;
  unit: string | null;
  targetMin: number | null;
  targetMax: number | null;
  notes: string | null;
};
export type FailureModeDto = {
  code: string;
  symptom: string;
  likelyCause: string | null;
  mitigation: string | null;
};
export type TargetSetpointDto = {
  tagCode: string;
  targetValue: number;
  tolerance: number | null;
  unit: string | null;
};
export type RecipeCreateRequest = {
  siteId: string;
  lineId: string;
  code: string;
  name: string;
  description: string | null;
};
export type RecipeUpdateRequest = { name: string; description: string | null };
export type RecipeVersionSummaryResponse = {
  id: string;
  recipeId: string;
  versionNumber: number;
  status: RecipeVersionStatus;
  productFamily: string | null;
  configHash: string | null;
  createdBy: string;
  createdAt: string;
  approvedBy: string | null;
  approvedAt: string | null;
};
export type RecipeResponse = {
  id: string;
  siteId: string;
  lineId: string;
  code: string;
  name: string;
  description: string | null;
  ownerActorId: string;
  createdAt: string;
  versions: RecipeVersionSummaryResponse[];
};
export type RecipeVersionCreateRequest = {
  productFamily: string | null;
  cqa: CqaDto[] | null;
  failureModes: FailureModeDto[] | null;
  cloneFromVersionId: string | null;
};
export type RecipeVersionUpdateRequest = {
  productFamily: string | null;
  cqa: CqaDto[];
  failureModes: FailureModeDto[];
};
export type RecipePhaseRequest = {
  sequenceOrder: number;
  phaseCode: string;
  name: string;
  phaseObjective: string | null;
  entryCriteria: string | null;
  exitCriteria: string | null;
  targetDurationSec: number | null;
  maxDurationSec: number | null;
  targetSetpoints: TargetSetpointDto[];
  allowedManipulatedTags: string[];
};
export type RecipePhaseReplaceRequest = { phases: RecipePhaseRequest[] };
export type RecipePhaseResponse = RecipePhaseRequest & {
  id: string;
  recipeVersionId: string;
};
export type SignalCompatibilityWarningDto = {
  code: "DEADBAND_COARSE_FOR_SPAN" | "DEADBAND_EXCEEDS_TOLERANCE_RATIO" | "DEADBAND_COARSE_FOR_WINDOW" | string;
  tagCode: string;
  configuredDeadband: number;
  recommendedMaxDeadband: number | null;
  windowSec: number;
  minResolvableD1: number;
  minResolvableD2: number;
  message: string;
};

// Rule AST & Rules
export type GroupCondition = { type: "ALL" | "ANY"; conditions: RuleCondition[] };
export type PredicateCondition = {
  type: "PREDICATE";
  metric: SignalMetric;
  tagCode: string | null;
  operator: ComparisonOperator;
  threshold: number | null;
  low: number | null;
  high: number | null;
  minR2: number | null;
};
export type RuleCondition = GroupCondition | PredicateCondition;
export type RuleAction = {
  targetTagCode: string | null;
  calculationMode: TargetCalculationMode | null;
  value: number | null;
  proposalTtlSeconds: number | null;
  reasonTemplate: string | null;
  alertSeverity: string | null;
  alertMessage: string | null;
};
export type RecipeRuleRequest = {
  phaseId: string | null;
  ruleKey: string;
  name: string;
  priority: number;
  executionMode: RuleExecutionMode;
  condition: RuleCondition;
  action: RuleAction;
  dwellSeconds: number;
  cooldownSeconds: number;
  maxDeltaPerCommand: number | null;
  maxAutoCommandsPerHour: number | null;
  maxAutoCommandsPerBatch: number | null;
  ownerActorId: string;
  enabled: boolean;
};
export type RecipeRuleResponse = RecipeRuleRequest & {
  id: string;
  recipeVersionId: string;
  phaseCode: string | null;
  priorApprovedWriteAvailable: boolean;
};
export type RecipeVersionDetailResponse = {
  id: string;
  recipeId: string;
  siteId: string;
  lineId: string;
  recipeCode: string;
  versionNumber: number;
  status: RecipeVersionStatus;
  productFamily: string | null;
  cqa: CqaDto[];
  failureModes: FailureModeDto[];
  configHash: string | null;
  createdBy: string;
  createdAt: string;
  approvedBy: string | null;
  approvedAt: string | null;
  phases: RecipePhaseResponse[];
  signalWarnings: SignalCompatibilityWarningDto[];
  rules: RecipeRuleResponse[];
};

// Batches, Live Signals, Automation & Proposals
export type BatchCreateRequest = {
  siteId: string;
  lineId: string;
  recipeVersionId: string;
  batchCode: string;
  startImmediately: boolean;
  batchContext: Record<string, unknown> | null;
  notes: string | null;
};
export type BatchLifecycleNoteRequest = { notes: string | null };
export type BatchCompleteRequest = { outcomeGrade: string | null; notes: string | null };
export type BatchPhaseTransitionRequest = { toPhaseId: string };
export type BatchPhaseSummaryDto = { id: string; sequenceOrder: number; phaseCode: string; name: string };
export type BatchRunResponse = {
  id: string;
  siteId: string;
  lineId: string;
  recipeVersionId: string;
  recipeCode: string;
  recipeVersionNumber: number;
  batchCode: string;
  status: BatchRunStatus;
  currentPhaseId: string | null;
  currentPhase: BatchPhaseSummaryDto | null;
  autoCommandEnabled: boolean;
  batchContext: Record<string, unknown> | null;
  createdBy: string;
  createdAt: string;
  startedBy: string | null;
  startedAt: string | null;
  endedAt: string | null;
  outcomeGrade: string | null;
  notes: string | null;
};
export type BatchRunPageResponse = {
  items: BatchRunResponse[];
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
};
export type BatchPhaseHistoryResponse = {
  id: string;
  batchRunId: string;
  fromPhaseId: string | null;
  fromPhaseCode: string | null;
  toPhaseId: string;
  toPhaseCode: string;
  transitionSource: PhaseTransitionSource;
  actorOrRuleId: string;
  transitionedAt: string;
};
export type TagLiveSignalDto = {
  tagCode: string;
  unit: string | null;
  mode: string;
  status: BatchLiveSignalStatus;
  filteredValue: number | null;
  d1Value: number | null;
  d2Value: number | null;
  r2: number | null;
  sampleCount: number;
  minSamplesRequired: number;
  windowSec: number;
  valid: boolean;
  lastSampleAt: string | null;
  resetReason: string | null;
  lastReplayAt: string | null;
  replayCount: number;
};
export type BatchLiveSignalsResponse = {
  batchRunId: string;
  siteId: string;
  lineId: string;
  recipeVersionId: string;
  batchCode: string;
  batchStatus: BatchRunStatus;
  currentPhaseId: string | null;
  liveTrackingActive: boolean;
  edgeHealthStatus: string;
  windowSec: number;
  evaluatedAt: string;
  signals: TagLiveSignalDto[];
};
export type LineAutomationPolicyRequest = { autoCommandEnabled: boolean };
export type LineAutomationPolicyResponse = {
  siteId: string;
  lineId: string;
  globalAutoCommandEnabled: boolean;
  lineAutoCommandEnabled: boolean;
  updatedBy: string;
  updatedAt: string | null;
};
export type BatchAutomationToggleRequest = { autoCommandEnabled: boolean };
export type BatchAutomationStatusResponse = {
  batchRunId: string;
  siteId: string;
  lineId: string;
  globalAutoCommandEnabled: boolean;
  lineAutoCommandEnabled: boolean;
  batchAutoCommandEnabled: boolean;
  circuitOpen: boolean;
  consecutiveAutoFailures: number;
  circuitBreakerThreshold: number;
  effectiveAutoCommandArmed: boolean;
};
export type AutoControlBlocker = { code: string; message: string };
export type AutoControlReadinessResponse = {
  batchRunId: string;
  globalAutoCommandEnabled: boolean;
  lineAutoCommandEnabled: boolean;
  batchAutoCommandEnabled: boolean;
  autoCommandArmedAt: string | null;
  autoCommandArmEpoch: number;
  circuitOpen: boolean;
  consecutiveAutoFailures: number;
  circuitBreakerThreshold: number;
  recipeVersionStatus: string;
  recipeOwnerActorId: string | null;
  approvedBy: string | null;
  edgeHealth: string;
  ready: boolean;
  blockers: AutoControlBlocker[];
};
export type RulePromoteRequest = {
  backtestBatchRunId: string | null;
  usePriorApprovedWrites: boolean;
  maxDeltaPerCommand: number;
  maxAutoCommandsPerHour: number;
  maxAutoCommandsPerBatch: number;
  cooldownSeconds: number | null;
};
export type RulePromoteResponse = {
  sourceVersionId: string;
  draftVersionId: string;
  draftStatus: string;
  ruleId: string;
  ruleKey: string;
  executionMode: RuleExecutionMode;
  safetySummary: string[];
};
export type QuickRuleCondition = {
  comparator: string;
  threshold: number;
  dwellSeconds: number;
};
export type QuickRuleSafety = {
  cooldownSeconds: number | null;
  accelerationComparator: string | null;
  accelerationPerSecond2: number | null;
};
export type QuickRuleRequest = {
  siteId: string;
  lineId: string;
  sensorTagCode: string;
  condition: QuickRuleCondition;
  targetTagCode: string;
  targetValue: number;
  startingMode: RuleExecutionMode;
  safety: QuickRuleSafety | null;
};
export type QuickRuleResponse = {
  recipeId: string;
  recipeVersionId: string;
  versionStatus: string;
  phaseId: string;
  ruleId: string;
  ruleKey: string;
  executionMode: RuleExecutionMode;
  approvalRequired: boolean;
};
export type RecipeCommandProposalResponse = {
  id: string;
  batchRunId: string;
  recipeRuleId: string;
  ruleKey: string;
  phaseId: string | null;
  phaseCode: string | null;
  siteId: string;
  lineId: string;
  tagCode: string;
  proposedValue: string;
  reason: string;
  triggerVector: Record<string, unknown> | null;
  status: ProposalStatus;
  createdAt: string;
  expiresAt: string;
  commandId: string | null;
  reviewedBy: string | null;
  reviewedAt: string | null;
  reviewNote: string | null;
};
export type ProposalRejectRequest = { reviewNote: string };
export type RecipeRuleExecutionLogResponse = {
  id: string;
  batchRunId: string;
  recipeRuleId: string;
  ruleKey: string | null;
  phaseId: string | null;
  triggeredAt: string;
  inputVector: Record<string, unknown> | null;
  executionMode: RuleExecutionMode;
  outcome: RuleExecutionOutcome;
  detail: string | null;
  commandId: string | null;
  proposalId: string | null;
  commandStatus: string | null;
  commandRejectionReason: string | null;
};
export type RecipeRuleExecutionLogPageResponse = {
  items: RecipeRuleExecutionLogResponse[];
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
};
export type RecipeDemoStatusResponse = { enabled: boolean };
export type RecipeDemoSeedResponse = {
  recipeId: string;
  versionId: string;
  phaseId: string;
  ruleIds: string[];
  seeded: boolean;
};

export type RecipeFieldErrorDetail = { field: string; message: string };
export type RecipeErrorResponse = {
  code: string;
  message: string;
  fieldErrors: RecipeFieldErrorDetail[];
};
