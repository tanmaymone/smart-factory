import type { ActorRole } from "@/lib/types";

export type LogbookFieldError = { field: string; message: string };

export type LogbookErrorResponse = {
  code: string;
  message: string;
  fieldErrors: LogbookFieldError[];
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
  discrepancyDelta: number | null;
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

export type ReadingEntryInput = { parameterId: string; valueText: string };

export type SubmitRoundReadingsRequest = {
  equipmentId: string;
  submissionId?: string;
  clientCapturedAt?: string;
  entries: ReadingEntryInput[];
};

export type RecordedReadingItem = {
  id: string;
  parameterId: string;
  parameterName: string | null;
  valueText: string;
  valueNumeric: number | null;
  recordedAt: string;
  clientCapturedAt: string | null;
  hasEvidence: boolean;
  evidenceUrl: string | null;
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
  parameterId: string;
  parameterName: string;
  unit: string | null;
  minValue: number | null;
  maxValue: number | null;
  valueText: string;
  valueNumeric: number | null;
  recordedBy: string;
  recordedAt: string;
  clientCapturedAt: string | null;
  hasEvidence: boolean;
  evidenceUrl: string | null;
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
};

export type QrScanGrantRecord = {
  token: string;
  grantedAt: number;
  expiresAt: number;
};