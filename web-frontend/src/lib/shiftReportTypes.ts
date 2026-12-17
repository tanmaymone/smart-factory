export type ShiftRunStatus = "CLAIMED" | "DISPATCHING" | "SENT" | "FAILED";
export type ShiftAiStatus = "PENDING" | "SKIPPED" | "OK" | "UNAVAILABLE" | "FAILED";
export type ShiftDeliveryOutcome = "SENT" | "SMTP_FAILED";

export type ShiftScheduleWriteRequest = {
  siteId: string;
  lineId: string;
  name: string;
  localStart: string;
  localEnd: string;
  weekdayMask: number;
  enabled: boolean;
};

export type ShiftScheduleUpdateRequest = {
  name: string;
  localStart: string;
  localEnd: string;
  weekdayMask: number;
  enabled: boolean;
};

export type ShiftScheduleResponse = {
  id: string;
  siteId: string;
  lineId: string;
  name: string;
  localStart: string;
  localEnd: string;
  weekdayMask: number;
  enabled: boolean;
  ownerActorId: string;
  timezone: string;
  createdAt: string;
  updatedAt: string;
};

export type ShiftRecipientWriteRequest = { email: string; enabled: boolean };

export type ShiftRecipientResponse = {
  id: string;
  scheduleId: string;
  email: string;
  enabled: boolean;
  createdAt: string;
};

export type ShiftReportTriggerRequest =
  | Record<string, never>
  | { shiftWindowStart: string; shiftWindowEnd: string };

export type TagStats = {
  tagCode: string;
  sampleCount: number;
  min: number | null;
  max: number | null;
  avg: number | null;
  badQualityCount: number;
};

export type AlarmNow = {
  tagCode: string;
  numericValue: number | null;
  alarmFrozen: boolean;
  sampleTimestamp: string;
  observedAt: string;
};

export type TelemetrySection = {
  tags: TagStats[];
  badQualityCount: number;
  truncated: boolean;
  alarmsNow: AlarmNow[];
};

export type CommandFailure = {
  commandId: string;
  tagCode: string;
  status: string;
  originType: string;
  batchRunId: string | null;
  recipeRuleId: string | null;
  proposalId: string | null;
  aiSuggestionId: string | null;
  createdAt: string;
};

export type CommandsSection = {
  total: number;
  byStatus: Record<string, number>;
  byOriginType: Record<string, number>;
  failures: CommandFailure[];
};

export type ReadingItem = {
  readingId: string;
  parameterId: string;
  adhoc: boolean;
  name: string;
  unit: string;
  valueNumeric: number | null;
  linkedTagCode: string | null;
  discrepancy: boolean;
  recordedAt: string;
};

export type CorrectionItem = {
  correctionId: string;
  action: string;
  name: string;
  correctedAt: string;
};

export type LogbookSection = {
  readingCount: number;
  adhocCount: number;
  correctionCount: number;
  discrepancyCount: number;
  readings: ReadingItem[];
  corrections: CorrectionItem[];
};

export type RuleOutcomeCount = { mode: string; outcome: string; count: number };

export type BatchSection = {
  batchId: string;
  batchCode: string;
  status: string;
  outcomeGrade: string | null;
  phaseCode: string | null;
  ruleOutcomes: RuleOutcomeCount[];
};

export type ShiftReportSnapshot = {
  siteId: string;
  lineId: string;
  timezone: string;
  windowStart: string;
  windowEnd: string;
  generatedAt: string;
  telemetry: TelemetrySection;
  commands: CommandsSection;
  logbook: LogbookSection;
  batches: BatchSection[];
};

export type AnomalyItem = { statement: string; evidenceKeys: string[] };

export type ShiftReportAiSummary = {
  executiveSummary: string;
  highlights: string[];
  anomalies: AnomalyItem[];
  handoffWatchItems: string[];
  disclaimer: string;
  confidence: number | null;
};

export type ShiftReportDryRunResponse = {
  shiftWindowStart: string;
  shiftWindowEnd: string;
  timezone: string;
  aiStatus: string;
  aiErrorCode: string | null;
  snapshot: ShiftReportSnapshot | null;
  aiSummary: ShiftReportAiSummary | null;
};

export type ShiftDeliveryResponse = {
  id: string;
  attemptNo: number;
  recipientEmail: string;
  outcome: ShiftDeliveryOutcome | string;
  detail: string | null;
  attemptedAt: string;
};

export type ShiftReportRunResponse = {
  id: string;
  scheduleId: string;
  siteId: string;
  lineId: string;
  shiftWindowStart: string;
  shiftWindowEnd: string;
  status: ShiftRunStatus | string;
  claimEpoch: number;
  aiStatus: string;
  aiErrorCode: string | null;
  createdAt: string;
  updatedAt: string;
  deliveries: ShiftDeliveryResponse[];
  snapshot: ShiftReportSnapshot | null;
  aiSummary: ShiftReportAiSummary | null;
};

export type ShiftReportRunListItem = {
  id: string;
  scheduleId: string;
  siteId: string;
  lineId: string;
  shiftWindowStart: string;
  shiftWindowEnd: string;
  status: string;
  claimEpoch: number;
  aiStatus: string;
  createdAt: string;
  updatedAt: string;
};

export type ShiftReportRunPageResponse = {
  items: ShiftReportRunListItem[];
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
};

export type ShiftReportErrorResponse = {
  code: string;
  message: string;
  fieldErrors: { field: string; message: string }[];
};

export type RecipientDraft = { email: string; enabled: boolean; clientKey: string };

export type RecipientsLiftedState = {
  scheduleId: string | null;
  loading: boolean;
  enabledCount: number;
};

export type ManualRunDialogSnapshot = {
  schedule: ShiftScheduleResponse;
  siteTimezone: string;
  scopeKey: string;
};