import type { ActorRole } from "@/lib/types";

export type LogbookFieldError = { field: string; message: string };

export type LogbookErrorResponse = {
  code: string;
  message: string;
  fieldErrors: LogbookFieldError[];
};

export type DiscrepancySuppressedReason =
  | "NO_THRESHOLD"
  | "LIVE_UNAVAILABLE"
  | "TELEMETRY_STALE"
  | "QUALITY_NOT_GOOD"
  | "LIVE_NON_NUMERIC"
  | "MANUAL_VALUE_MISSING"
  | null;

export type LinkedTelemetryView = {
  tagId: string;
  tagCode: string;
  liveValue: unknown;
  liveNumericValue: number | null;
  liveQuality: string | null;
  liveTimestamp: string | null;
  ageMs: number | null;
  stale: boolean;
  staleReason: string | null;
  discrepancyDelta: number | null;
  discrepancyFlag: boolean;
  discrepancySuppressedReason: DiscrepancySuppressedReason;
};

export type LogbookParameterResponse = {
  id: string;
  equipmentId: string;
  name: string;
  unit: string | null;
  minValue: number | null;
  maxValue: number | null;
  active: boolean;
  linkedTagId: string | null;
  linkedTagCode: string | null;
  discrepancyDelta: number | null;
  liveTelemetry: LinkedTelemetryView | null;
};

export type EquipmentByQrResponse = {
  id: string;
  siteId: string;
  lineId: string;
  siteName: string;
  lineName: string;
  areaName: string | null;
  businessId: string;
  qrToken: string;
  qrUrl: string;
  active: boolean;
  parameters: LogbookParameterResponse[];
};

export type LogbookEquipmentResponse = {
  id: string;
  siteId: string;
  lineId: string;
  areaId: string | null;
  areaName: string | null;
  siteName: string;
  lineName: string;
  businessId: string;
  qrToken: string;
  qrUrl: string;
  active: boolean;
  createdAt: string;
  updatedAt: string;
  parameters: LogbookParameterResponse[];
};

export type CatalogImportResponse = {
  siteId: string;
  lineId: string;
  rowsProcessed: number;
  areasCreated: number;
  equipmentCreated: number;
  equipmentUpdated: number;
  parametersCreated: number;
  parametersUpdated: number;
};

export type UpdateLogbookParameterRequest = {
  unit?: string | null;
  minValue?: number | null;
  maxValue?: number | null;
  active?: boolean;
  linkedTagId?: string | null;
  discrepancyDelta?: number | null;
  clearLinkedTag?: boolean;
  clearDiscrepancyDelta?: boolean;
};

export type AccessActorResponse = {
  actorId: string;
  displayName: string;
  role: ActorRole;
  enabled: boolean;
};

export type FieldCredentialSummaryResponse = {
  id: string;
  actorId: string;
  credentialIdBase64Url: string;
  label: string | null;
  transports: string[];
  signCount: number;
  createdAt: string;
  lastUsedAt: string | null;
};

export type EnrollmentTokenSummaryResponse = {
  tokenId: string;
  tokenPrefix: string;
  issuedBy: string;
  createdAt: string;
  expiresAt: string;
};

export type ActorFieldCredentialsResponse = {
  actorId: string;
  displayName: string;
  hasFaceReference: boolean;
  webauthnCredentials: FieldCredentialSummaryResponse[];
  activeEnrollmentTokens: EnrollmentTokenSummaryResponse[];
};

export type IssueEnrollmentTokenRequest = { ttlSeconds?: number };

export type EnrollmentTokenCreatedResponse = {
  tokenId: string;
  actorId: string;
  tokenPrefix: string;
  enrollmentToken: string;
  enrollmentUrl: string;
  createdAt: string;
  expiresAt: string;
};

export type WebAuthnRegisterOptionsResponse = {
  challenge: string;
  rp: { id: string; name: string };
  user: { id: string; name: string; displayName: string };
  pubKeyCredParams: { type: string; alg: number }[];
  timeout: number;
  attestation: string;
  authenticatorSelection: {
    residentKey: string;
    requireResidentKey: boolean;
    userVerification: string;
  };
  excludeCredentials: { type: string; id: string; transports: string[] }[];
  challengeExpiresAt: string;
};

export type WebAuthnRegisterVerifyRequest = {
  enrollmentToken: string;
  label?: string | null;
  id: string;
  rawId: string;
  type: string;
  transports: string[];
  response: { clientDataJSON: string; attestationObject: string };
};

export type FieldAuthChallengeRequest = { actorId?: string | null };

export type FieldAuthChallengeResponse = {
  challengeId: string;
  challenge: string;
  rpId: string;
  timeout: number;
  userVerification: string;
  allowCredentials: { type: string; id: string; transports: string[] }[];
  challengeExpiresAt: string;
};

export type FieldAuthVerifyRequest = {
  challengeId: string;
  id: string;
  rawId: string;
  type: string;
  response: {
    clientDataJSON: string;
    authenticatorData: string;
    signature: string;
    userHandle?: string | null;
  };
};

export type FieldAuthVerifyResponse = {
  actorId: string;
  displayName: string;
  role: ActorRole;
  stepUpExpiresAt: string;
  csrfToken: string;
};

export type EvidenceReviewView = {
  verdict: "PENDING" | "OK" | "NOT_OK" | "UNAVAILABLE";
  issues: string | null;
};

export type ReadingEntryInput =
  | { parameterId: string; valueText: string; evidenceRef: string; adhocName?: never; adhocUnit?: never }
  | {
      adhocName: string;
      valueText: string;
      evidenceRef: string;
      adhocUnit?: string | null;
      parameterId?: never;
    };

export type SubmitRoundReadingsRequest = {
  equipmentId: string;
  submissionId?: string;
  clientCapturedAt?: string;
  entries: ReadingEntryInput[];
};

export type RecordedReadingItem = {
  id: string;
  parameterId: string | null;
  parameterName: string | null;
  unit: string | null;
  unregistered: boolean;
  valueText: string;
  valueNumeric: number | null;
  recordedAt: string;
  clientCapturedAt: string | null;
  hasEvidence: boolean;
  evidenceUrl: string | null;
  evidenceReview: EvidenceReviewView | null;
};

export type SubmitRoundReadingsResponse = {
  idempotencyKey: string;
  equipmentId: string;
  siteId: string;
  lineId: string;
  recordedBy: string;
  recordedAt: string;
  insertedCount: number;
  deduplicatedCount: number;
  readings: RecordedReadingItem[];
};

export type CorrectionRequestStatus = "PENDING" | "APPROVED" | "REJECTED" | null;

export type ReadingHistoryItem = {
  id: string;
  siteId: string;
  lineId: string;
  equipmentId: string;
  equipmentBusinessId: string;
  parameterId: string | null;
  parameterName: string;
  unit: string | null;
  unregistered: boolean;
  minValue: number | null;
  maxValue: number | null;
  valueText: string;
  valueNumeric: number | null;
  recordedBy: string;
  recordedAt: string;
  clientCapturedAt: string | null;
  hasEvidence: boolean;
  evidenceUrl: string | null;
  evidenceReview: EvidenceReviewView | null;
  updatedBy: string | null;
  correctionRequestStatus: CorrectionRequestStatus;
};

export type ReadingHistoryPageResponse = {
  items: ReadingHistoryItem[];
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
};

export type ReadingSeriesPoint = {
  readingId: string;
  recordedAt: string;
  valueNumeric: number;
  recordedBy: string;
};

export type ReadingSeriesStatsSummary = {
  sampleCount: number;
  max: number | null;
  avg: number | null;
  stdDev: number | null;
};

export type ReadingSeriesStatsBucket = {
  time: string;
  sampleCount: number;
  max: number | null;
  avg: number | null;
  stdDev: number | null;
};

export type ReadingSeriesResponse = {
  equipmentId: string;
  equipmentBusinessId: string;
  parameterId: string;
  parameterName: string;
  unit: string | null;
  minValue: number | null;
  maxValue: number | null;
  limit: number;
  truncated: boolean;
  points: ReadingSeriesPoint[];
  interval: string | null;
  summary: ReadingSeriesStatsSummary | null;
  buckets: ReadingSeriesStatsBucket[] | null;
};

export type QrScanGrantRecord = {
  token: string;
  grantedAt: number;
  expiresAt: number;
};

export type MonitorParameterStatus = "ok" | "out_of_range" | "no_reading";

export type MonitorSummary = {
  readingsCount: number;
  operatorsCount: number;
  totalParameters: number;
  okCount: number;
  outOfRangeCount: number;
  noReadingCount: number;
  discrepancyCount: number;
};

export type MonitorParameterLatest = {
  parameterId: string | null;
  parameterName: string;
  unit: string | null;
  unregistered: boolean;
  minValue: number | null;
  maxValue: number | null;
  status: MonitorParameterStatus;
  latestReadingId: string | null;
  latestValueText: string | null;
  latestValueNumeric: number | null;
  recordedBy: string | null;
  recordedAt: string | null;
  hasEvidence: boolean;
  evidenceUrl: string | null;
  evidenceReview: EvidenceReviewView | null;
  linkedTagId: string | null;
  linkedTagCode: string | null;
  discrepancyDelta: number | null;
  liveTelemetry: LinkedTelemetryView | null;
};

export type MonitorEquipmentItem = {
  equipmentId: string;
  siteId: string;
  lineId: string;
  areaName: string | null;
  businessId: string;
  qrToken: string;
  parameters: MonitorParameterLatest[];
};

export type MonitorRecentReadingItem = {
  readingId: string;
  siteId: string;
  lineId: string;
  areaName: string | null;
  equipmentId: string;
  equipmentBusinessId: string;
  equipmentQrToken: string;
  parameterId: string | null;
  parameterName: string;
  unit: string | null;
  unregistered: boolean;
  minValue: number | null;
  maxValue: number | null;
  status: "ok" | "out_of_range";
  valueText: string;
  valueNumeric: number | null;
  recordedBy: string;
  recordedAt: string;
  hasEvidence: boolean;
  evidenceUrl: string | null;
  evidenceReview: EvidenceReviewView | null;
};

export type LogbookMonitorOverviewResponse = {
  siteId: string;
  lineId: string | null;
  from: string;
  to: string;
  summary: MonitorSummary;
  equipment: MonitorEquipmentItem[];
  recentReadings: MonitorRecentReadingItem[];
};

export type LogbookExportCountResponse = {
  count: number;
  siteId: string;
  lineId: string | null;
  from: string;
  to: string;
};

export type CorrectionAction = "UPDATE" | "DELETE";

export type CreateCorrectionRequest = {
  readingId: string;
  action: CorrectionAction;
  proposedValueText?: string | null;
  reason: string;
};

export type ReviewCorrectionRequest = {
  reviewNote?: string | null;
};

export type CreateCorrectionRequestResponse = {
  id: string;
  readingId: string;
  status: string;
  requestedAt: string;
};

export type CorrectionRequestItem = {
  id: string;
  readingId: string;
  siteId: string;
  lineId: string;
  equipmentId: string | null;
  equipmentBusinessId: string | null;
  parameterId: string | null;
  parameterName: string | null;
  unit: string | null;
  unregistered: boolean;
  minValue: number | null;
  maxValue: number | null;
  action: CorrectionAction;
  status: CorrectionRequestStatus;
  priorValueText: string | null;
  priorValueNumeric: number | null;
  proposedValueText: string | null;
  proposedValueNumeric: number | null;
  newValueText: string | null;
  newValueNumeric: number | null;
  reason: string;
  recordedBy: string | null;
  recordedAt: string | null;
  hasEvidence: boolean;
  evidenceUrl: string | null;
  evidenceReview: EvidenceReviewView | null;
  requestedBy: string;
  requestedAt: string;
  reviewedBy: string | null;
  reviewedAt: string | null;
  reviewNote: string | null;
  correctionRecordId: string | null;
};

export type CorrectionRequestPageResponse = {
  items: CorrectionRequestItem[];
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
};

export type CreateAssignmentRequest = {
  operatorActorId: string;
  supervisorActorId: string;
  siteId: string;
};

export type OperatorSupervisorAssignmentResponse = {
  operatorActorId: string;
  operatorDisplayName: string;
  supervisorActorId: string;
  supervisorDisplayName: string;
  siteId: string;
  assignedBy: string;
  assignedAt: string;
};

export type LogbookAuditKind =
  | "area"
  | "equipment"
  | "parameter"
  | "assignment"
  | "field_credential"
  | "correction_requested"
  | "correction_approved"
  | "correction_rejected";

export type LogbookAuditEventItem = {
  id: string;
  kind: LogbookAuditKind;
  action: string;
  siteId: string | null;
  lineId: string | null;
  entityId: string;
  actorId: string;
  summary: string;
  detailsJson: string | null;
  occurredAt: string;
  evidenceUrl?: string | null;
  evidenceReview?: EvidenceReviewView | null;
};

export type LogbookAuditPageResponse = {
  items: LogbookAuditEventItem[];
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
};

export type CorrectionModalReading = {
  readingId: string;
  equipmentBusinessId: string;
  parameterName: string;
  valueText: string;
  unit: string | null;
};

export type ShiftTimelineEventType = "COMMAND_AUDIT" | "ROUND_READING" | "READING_CORRECTION";

export type ShiftTimelineCommandDetail = {
  commandId: string;
  tagCode: string;
  requestedValue: string;
  previousValue: string | null;
  appliedValue: string | null;
  status: string;
  reason: string;
  rejectionReason: string | null;
  ackedAt: string | null;
};

export type ShiftTimelineReadingDetail = {
  readingId: string;
  equipmentId: string;
  equipmentBusinessId: string;
  areaName: string | null;
  parameterId: string | null;
  parameterName: string;
  unit: string | null;
  unregistered: boolean;
  valueText: string;
  valueNumeric: number | null;
  hasEvidence: boolean;
  evidenceUrl: string | null;
  evidenceReview: EvidenceReviewView | null;
  updatedBy: string | null;
};

export type ShiftTimelineCorrectionDetail = {
  correctionId: string;
  requestId: string | null;
  readingId: string;
  action: CorrectionAction;
  equipmentId: string;
  equipmentBusinessId: string | null;
  parameterId: string | null;
  parameterName: string | null;
  unit: string | null;
  unregistered: boolean;
  priorValueText: string;
  priorValueNumeric: number | null;
  newValueText: string | null;
  newValueNumeric: number | null;
  recordedBy: string;
  recordedAt: string;
  requestedBy: string | null;
  correctedBy: string;
  reason: string | null;
  reviewNote: string | null;
};

export type ShiftTimelineItem = {
  eventId: string;
  eventType: ShiftTimelineEventType;
  occurredAt: string;
  siteId: string;
  lineId: string;
  actorId: string;
  summary: string;
  command: ShiftTimelineCommandDetail | null;
  reading: ShiftTimelineReadingDetail | null;
  correction: ShiftTimelineCorrectionDetail | null;
};

export type ShiftTimelinePageResponse = {
  siteId: string;
  lineId: string | null;
  from: string;
  to: string;
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
  items: ShiftTimelineItem[];
};

export type EligibleActiveTagResponse = {
  tagId: string;
  siteId: string;
  lineId: string;
  tagCode: string;
  description: string;
  dataType: string;
  unit: string | null;
  minValue: number | null;
  maxValue: number | null;
  writable: boolean;
  suggestedParameterName: string;
  alreadyLinkedCount: number;
};

export type ActiveTagParameterSpec = {
  tagId: string;
  parameterName?: string | null;
  unit?: string | null;
  minValue?: number | null;
  maxValue?: number | null;
  discrepancyDelta?: number | null;
};

export type CreateParametersFromActiveTagsRequest = {
  siteId: string;
  lineId: string;
  equipmentId?: string | null;
  equipmentBusinessId?: string | null;
  areaName?: string | null;
  items: ActiveTagParameterSpec[];
};

export type CreateParametersFromActiveTagsResponse = {
  equipmentId: string;
  siteId: string;
  lineId: string;
  equipmentBusinessId: string;
  areaName: string | null;
  qrToken: string;
  qrUrl: string;
  equipmentCreated: boolean;
  parametersCreated: number;
  parametersUpdated: number;
  parameters: LogbookParameterResponse[];
};