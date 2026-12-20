export type RecipeVersionStatus = "DRAFT" | "APPROVED" | "ARCHIVED";
export type SignalMetric = "VALUE" | "D1" | "D2";
export type ComparisonOperator = "GT" | "GTE" | "LT" | "LTE" | "BETWEEN" | "OUTSIDE";

export type RecipeFieldErrorDetail = { field: string; message: string };

export type RecipeErrorResponse = {
  code: string;
  message: string;
  fieldErrors: RecipeFieldErrorDetail[];
};

export type GroupCondition = { type: "ALL" | "ANY"; conditions: RuleCondition[] };
export type PredicateCondition = {
  type: "PREDICATE";
  metric: SignalMetric;
  tagCode: string;
  operator: ComparisonOperator;
  threshold: number | null;
  low: number | null;
  high: number | null;
  minR2: number | null;
};
export type RuleCondition = GroupCondition | PredicateCondition;

export type RuleAction = {
  targetTagCode: string;
  targetValue: number;
  maxDeltaPerCommand?: number | null;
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
  live: boolean;
  liveVersionId: string | null;
  liveEpoch: number;
  notLiveReason: string | null;
  liveChangedBy: string | null;
  liveChangedAt: string | null;
  versions: RecipeVersionSummaryResponse[];
};

export type SignalCompatibilityWarningDto = {
  code: string;
  tagCode: string;
  configuredDeadband: number;
  recommendedMaxDeadband: number | null;
  windowSec: number;
  minResolvableD1: number;
  minResolvableD2: number;
  message: string;
};

export type RecipeVersionDetailResponse = {
  id: string;
  recipeId: string;
  siteId: string;
  lineId: string;
  recipeCode: string;
  versionNumber: number;
  status: RecipeVersionStatus;
  condition: RuleCondition | null;
  action: RuleAction | null;
  dwellSeconds: number;
  cooldownSeconds: number;
  configHash: string | null;
  createdBy: string;
  createdAt: string;
  approvedBy: string | null;
  approvedAt: string | null;
  live: boolean;
  liveVersionId: string | null;
  liveEpoch: number;
  notLiveReason: string | null;
  signalWarnings: SignalCompatibilityWarningDto[];
};

export type RecipeVersionCreateRequest = { cloneFromVersionId: string | null };
export type RecipeVersionUpdateRequest = {
  condition: RuleCondition | null;
  action: RuleAction | null;
  dwellSeconds: number;
  cooldownSeconds: number;
};

export type LiveToggleRequest = { live: boolean };
export type LiveToggleResponse = {
  recipeId: string;
  live: boolean;
  liveVersionId: string | null;
  liveEpoch: number;
  notLiveReason: string | null;
  liveChangedBy: string | null;
  liveChangedAt: string | null;
};

export type RecipeExecutionOutcome =
  | "MATCHED_DWELL_WAIT"
  | "SKIPPED_IN_FLIGHT"
  | "SKIPPED_COOLDOWN"
  | "BLOCKED_SIGNAL_INVALID"
  | "BLOCKED_EDGE_OFFLINE"
  | "BLOCKED_STEP_LIMIT"
  | "BLOCKED_CRITICAL_TAG"
  | "AUTO_DISPATCHED"
  | "AUTO_REJECTED_COMMAND"
  | "CIRCUIT_TRIPPED"
  | "INTERVENTION_REQUIRED";

export type ExecutionLogItem = {
  id: string;
  recipeId: string;
  recipeVersionId: string;
  triggeredAt: string;
  outcome: RecipeExecutionOutcome | string;
  detail: string | null;
  liveEpoch: number;
  commandId: string | null;
  commandStatus: string | null;
  commandRejectionReason: string | null;
  inputVector: Record<string, unknown>;
};

export type ExecutionLogPage = {
  items: ExecutionLogItem[];
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
};

export type LiveSignalDto = {
  tagCode: string;
  unit: string | null;
  status: string;
  value: number | null;
  d1: number | null;
  d2: number | null;
  r2: number | null;
  sampleCount: number;
  windowSec: number;
  valid: boolean;
  lastSampleAt: string | null;
  resetReason: string | null;
};

export type LiveSignalsResponse = {
  siteId: string;
  lineId: string;
  capturedAt: string;
  signals: LiveSignalDto[];
};