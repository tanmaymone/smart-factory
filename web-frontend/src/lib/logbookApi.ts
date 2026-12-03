import type {
  AccessActorResponse,
  ActorFieldCredentialsResponse,
  CatalogImportResponse,
  EnrollmentTokenCreatedResponse,
  EquipmentByQrResponse,
  FieldAuthChallengeResponse,
  FieldAuthVerifyResponse,
  IssueEnrollmentTokenRequest,
  LogbookEquipmentResponse,
  LogbookErrorResponse,
  LogbookExportCountResponse,
  LogbookMonitorOverviewResponse,
  LogbookParameterResponse,
  ReadingHistoryPageResponse,
  ReadingSeriesResponse,
  SubmitRoundReadingsRequest,
  SubmitRoundReadingsResponse,
  UpdateLogbookParameterRequest,
  WebAuthnRegisterOptionsResponse,
  WebAuthnRegisterVerifyRequest,
  CreateCorrectionRequest,
  CreateCorrectionRequestResponse,
  CorrectionRequestItem,
  CorrectionRequestPageResponse,
  ReviewCorrectionRequest,
  OperatorSupervisorAssignmentResponse,
  CreateAssignmentRequest,
  LogbookAuditPageResponse,
  ShiftTimelinePageResponse,
  EligibleActiveTagResponse,
  CreateParametersFromActiveTagsRequest,
  CreateParametersFromActiveTagsResponse,
} from "@/lib/logbookTypes";
import type { LatestTagState } from "@/lib/types";

const fetchInit: RequestInit = { credentials: "same-origin", cache: "no-store" };

export function parseLogbookError(payload: unknown): LogbookErrorResponse {
  if (payload == null || typeof payload !== "object") {
    return { code: "UNKNOWN", message: "Logbook request failed", fieldErrors: [] };
  }
  const body = payload as Partial<LogbookErrorResponse>;
  return {
    code: typeof body.code === "string" ? body.code : "UNKNOWN",
    message: typeof body.message === "string" ? body.message : "Logbook request failed",
    fieldErrors: Array.isArray(body.fieldErrors)
      ? body.fieldErrors.filter(
          (item): item is { field: string; message: string } =>
            item != null &&
            typeof item === "object" &&
            typeof (item as { field?: unknown }).field === "string" &&
            typeof (item as { message?: unknown }).message === "string",
        )
      : [],
  };
}

export function readCsrfTokenFromCookie(): string | null {
  if (typeof document === "undefined") return null;
  const match = document.cookie
    .split(";")
    .map((c) => c.trim())
    .find((c) => c.startsWith("XSRF-TOKEN="));
  if (!match) return null;
  return decodeURIComponent(match.substring("XSRF-TOKEN=".length));
}

export function buildLogbookWriteHeaders(idempotencyKey: string, csrfToken?: string | null): HeadersInit {
  const headers: Record<string, string> = {
    "Idempotency-Key": idempotencyKey,
  };
  const token = csrfToken ?? readCsrfTokenFromCookie();
  if (token) {
    headers["X-XSRF-TOKEN"] = token;
  }
  return headers;
}

export async function fetchEquipmentByQr(
  qrToken: string,
  signal?: AbortSignal,
): Promise<EquipmentByQrResponse> {
  const response = await fetch(`/api/logbook/equipment/by-qr/${encodeURIComponent(qrToken)}`, {
    ...fetchInit,
    signal,
  });
  if (!response.ok) {
    throw Object.assign(new Error("Equipment lookup failed"), {
      ...parseLogbookError(await response.json().catch(() => null)),
      status: response.status,
    });
  }
  return (await response.json()) as EquipmentByQrResponse;
}

export async function fieldAuthChallenge(actorId?: string | null, signal?: AbortSignal) {
  const response = await fetch("/api/logbook/field/auth/challenge", {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify(actorId ? { actorId } : {}),
    ...fetchInit,
    signal,
  });
  const payload = await response.json().catch(() => null);
  if (!response.ok) {
    throw Object.assign(new Error("Field auth challenge failed"), {
      ...parseLogbookError(payload),
      status: response.status,
    });
  }
  return payload as FieldAuthChallengeResponse;
}

export async function fieldAuthVerify(
  body: Record<string, unknown>,
  signal?: AbortSignal,
): Promise<FieldAuthVerifyResponse> {
  const response = await fetch("/api/logbook/field/auth/verify", {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify(body),
    ...fetchInit,
    signal,
  });
  const payload = await response.json().catch(() => null);
  if (!response.ok) {
    throw Object.assign(new Error("Field auth verify failed"), {
      ...parseLogbookError(payload),
      status: response.status,
    });
  }
  return payload as FieldAuthVerifyResponse;
}

export async function registerOptions(enrollmentToken: string, signal?: AbortSignal) {
  const response = await fetch("/api/logbook/field/credentials/register/options", {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify({ enrollmentToken }),
    ...fetchInit,
    signal,
  });
  const payload = await response.json().catch(() => null);
  if (!response.ok) {
    throw Object.assign(new Error("Register options failed"), {
      ...parseLogbookError(payload),
      status: response.status,
    });
  }
  return payload as WebAuthnRegisterOptionsResponse;
}

export async function registerVerify(body: WebAuthnRegisterVerifyRequest, signal?: AbortSignal) {
  const response = await fetch("/api/logbook/field/credentials/register/verify", {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify(body),
    ...fetchInit,
    signal,
  });
  const payload = await response.json().catch(() => null);
  if (!response.ok) {
    throw Object.assign(new Error("Register verify failed"), {
      ...parseLogbookError(payload),
      status: response.status,
    });
  }
  return payload;
}

export async function submitRoundReadingsJson(
  request: SubmitRoundReadingsRequest,
  idempotencyKey: string,
  signal?: AbortSignal,
): Promise<{ ok: true; body: SubmitRoundReadingsResponse } | { ok: false; status: number; error: LogbookErrorResponse }> {
  const response = await fetch("/api/logbook/readings", {
    method: "POST",
    headers: {
      "Content-Type": "application/json",
      ...buildLogbookWriteHeaders(idempotencyKey),
    },
    body: JSON.stringify(request),
    ...fetchInit,
    signal,
  });
  const payload = await response.json().catch(() => null);
  if (!response.ok) {
    return { ok: false, status: response.status, error: parseLogbookError(payload) };
  }
  return { ok: true, body: payload as SubmitRoundReadingsResponse };
}

export async function submitRoundReadingsMultipart(
  payloadJson: string,
  evidence: File | null,
  idempotencyKey: string,
  signal?: AbortSignal,
): Promise<{ ok: true; body: SubmitRoundReadingsResponse } | { ok: false; status: number; error: LogbookErrorResponse }> {
  const form = new FormData();
  form.append("payload", payloadJson);
  if (evidence) form.append("evidence", evidence);
  const response = await fetch("/api/logbook/readings", {
    method: "POST",
    headers: buildLogbookWriteHeaders(idempotencyKey),
    body: form,
    ...fetchInit,
    signal,
  });
  const payload = await response.json().catch(() => null);
  if (!response.ok) {
    return { ok: false, status: response.status, error: parseLogbookError(payload) };
  }
  return { ok: true, body: payload as SubmitRoundReadingsResponse };
}

export async function fetchReadingHistory(
  query: {
    qrToken: string;
    parameterId?: string;
    page?: number;
    size?: number;
  },
  signal?: AbortSignal,
): Promise<ReadingHistoryPageResponse> {
  const params = new URLSearchParams({ qrToken: query.qrToken });
  if (query.parameterId) params.set("parameterId", query.parameterId);
  params.set("page", String(query.page ?? 0));
  params.set("size", String(query.size ?? 50));
  const response = await fetch(`/api/logbook/readings/history?${params}`, { ...fetchInit, signal });
  if (!response.ok) {
    throw Object.assign(new Error("History failed"), {
      ...parseLogbookError(await response.json().catch(() => null)),
      status: response.status,
    });
  }
  return (await response.json()) as ReadingHistoryPageResponse;
}

export async function fetchReadingSeries(
  query: { qrToken: string; parameterId: string; limit?: number; from?: string; to?: string },
  signal?: AbortSignal,
): Promise<ReadingSeriesResponse> {
  const params = new URLSearchParams({
    qrToken: query.qrToken,
    parameterId: query.parameterId,
    limit: String(query.limit ?? 500),
  });
  if (query.from) params.set("from", query.from);
  if (query.to) params.set("to", query.to);
  const response = await fetch(`/api/logbook/readings/series?${params}`, { ...fetchInit, signal });
  if (!response.ok) {
    throw Object.assign(new Error("Series failed"), {
      ...parseLogbookError(await response.json().catch(() => null)),
      status: response.status,
    });
  }
  return (await response.json()) as ReadingSeriesResponse;
}

export async function listLogbookEquipment(
  siteId: string,
  lineId?: string,
  area?: string,
  signal?: AbortSignal,
): Promise<LogbookEquipmentResponse[]> {
  const params = new URLSearchParams({ siteId });
  if (lineId) params.set("lineId", lineId);
  if (area) params.set("area", area);
  const response = await fetch(`/api/logbook/admin/equipment?${params}`, { ...fetchInit, signal });
  if (!response.ok) {
    throw Object.assign(new Error("Equipment list failed"), {
      ...parseLogbookError(await response.json().catch(() => null)),
      status: response.status,
    });
  }
  return (await response.json()) as LogbookEquipmentResponse[];
}

export async function downloadCatalogTemplate(signal?: AbortSignal): Promise<Blob> {
  const response = await fetch("/api/logbook/admin/catalog/template", { ...fetchInit, signal });
  if (!response.ok) throw new Error("Template download failed");
  return response.blob();
}

export async function downloadCatalogExport(
  siteId: string,
  lineId: string,
  signal?: AbortSignal,
): Promise<Blob> {
  const params = new URLSearchParams({ siteId, lineId });
  const response = await fetch(`/api/logbook/admin/catalog/export?${params}`, { ...fetchInit, signal });
  if (!response.ok) throw new Error("Export failed");
  return response.blob();
}

export async function importCatalog(
  siteId: string,
  lineId: string,
  file: File,
  signal?: AbortSignal,
): Promise<CatalogImportResponse> {
  const form = new FormData();
  form.append("file", file);
  const response = await fetch(
    `/api/logbook/admin/catalog/import?siteId=${encodeURIComponent(siteId)}&lineId=${encodeURIComponent(lineId)}`,
    { method: "POST", body: form, ...fetchInit, signal },
  );
  const payload = await response.json().catch(() => null);
  if (!response.ok) {
    throw Object.assign(new Error("Import failed"), {
      ...parseLogbookError(payload),
      status: response.status,
    });
  }
  return payload as CatalogImportResponse;
}

export async function updateLogbookParameter(
  parameterId: string,
  body: UpdateLogbookParameterRequest,
  signal?: AbortSignal,
): Promise<LogbookParameterResponse> {
  const response = await fetch(`/api/logbook/admin/parameters/${parameterId}`, {
    method: "PUT",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify(body),
    ...fetchInit,
    signal,
  });
  const payload = await response.json().catch(() => null);
  if (!response.ok) {
    throw Object.assign(new Error("Parameter update failed"), {
      ...parseLogbookError(payload),
      status: response.status,
    });
  }
  return payload as LogbookParameterResponse;
}

export async function deleteLogbookEquipment(equipmentId: string, signal?: AbortSignal): Promise<void> {
  const response = await fetch(`/api/logbook/admin/equipment/${equipmentId}`, {
    method: "DELETE",
    ...fetchInit,
    signal,
  });
  if (response.status !== 204) {
    throw Object.assign(new Error("Delete equipment failed"), {
      ...parseLogbookError(await response.json().catch(() => null)),
      status: response.status,
    });
  }
}

export async function deleteLogbookParameter(parameterId: string, signal?: AbortSignal): Promise<void> {
  const response = await fetch(`/api/logbook/admin/parameters/${parameterId}`, {
    method: "DELETE",
    ...fetchInit,
    signal,
  });
  if (response.status !== 204) {
    throw Object.assign(new Error("Delete parameter failed"), {
      ...parseLogbookError(await response.json().catch(() => null)),
      status: response.status,
    });
  }
}

export async function listAccessActors(signal?: AbortSignal): Promise<AccessActorResponse[]> {
  const response = await fetch("/api/access/actors", { ...fetchInit, signal });
  if (!response.ok) throw new Error("Actors list failed");
  return (await response.json()) as AccessActorResponse[];
}

export async function fetchActorFieldCredentials(
  actorId: string,
  signal?: AbortSignal,
): Promise<ActorFieldCredentialsResponse> {
  const response = await fetch(
    `/api/logbook/admin/actors/${encodeURIComponent(actorId)}/field-credentials`,
    { ...fetchInit, signal },
  );
  const payload = await response.json().catch(() => null);
  if (!response.ok) {
    throw Object.assign(new Error("Field credentials failed"), {
      ...parseLogbookError(payload),
      status: response.status,
    });
  }
  return payload as ActorFieldCredentialsResponse;
}

export async function issueEnrollmentToken(
  actorId: string,
  body?: IssueEnrollmentTokenRequest,
  signal?: AbortSignal,
): Promise<EnrollmentTokenCreatedResponse> {
  const response = await fetch(
    `/api/logbook/admin/actors/${encodeURIComponent(actorId)}/field-credentials/enrollment-token`,
    {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify(body ?? {}),
      ...fetchInit,
      signal,
    },
  );
  const payload = await response.json().catch(() => null);
  if (!response.ok) {
    throw Object.assign(new Error("Issue token failed"), {
      ...parseLogbookError(payload),
      status: response.status,
    });
  }
  return payload as EnrollmentTokenCreatedResponse;
}

export async function revokeFieldCredential(
  actorId: string,
  credentialId: string,
  signal?: AbortSignal,
): Promise<void> {
  const response = await fetch(
    `/api/logbook/admin/actors/${encodeURIComponent(actorId)}/field-credentials/${credentialId}`,
    { method: "DELETE", ...fetchInit, signal },
  );
  if (response.status !== 204) {
    throw Object.assign(new Error("Revoke failed"), {
      ...parseLogbookError(await response.json().catch(() => null)),
      status: response.status,
    });
  }
}

export function equipmentQrPngUrl(equipmentId: string): string {
  return `/api/logbook/admin/qr/${equipmentId}.png`;
}

export async function fetchMonitorOverview(
  query: { siteId: string; lineId?: string; from?: string; to?: string },
  signal?: AbortSignal,
): Promise<LogbookMonitorOverviewResponse> {
  const params = new URLSearchParams({ siteId: query.siteId });
  if (query.lineId) params.set("lineId", query.lineId);
  if (query.from) params.set("from", query.from);
  if (query.to) params.set("to", query.to);
  const response = await fetch(`/api/logbook/monitor/overview?${params}`, { ...fetchInit, signal });
  if (!response.ok) {
    throw Object.assign(new Error("Monitor overview failed"), {
      ...parseLogbookError(await response.json().catch(() => null)),
      status: response.status,
    });
  }
  return (await response.json()) as LogbookMonitorOverviewResponse;
}

export async function fetchExportCount(
  query: { siteId: string; lineId?: string; from?: string; to?: string },
  signal?: AbortSignal,
): Promise<LogbookExportCountResponse> {
  const params = new URLSearchParams({ siteId: query.siteId });
  if (query.lineId) params.set("lineId", query.lineId);
  if (query.from) params.set("from", query.from);
  if (query.to) params.set("to", query.to);
  const response = await fetch(`/api/logbook/admin/readings/export/count?${params}`, {
    ...fetchInit,
    signal,
  });
  if (!response.ok) {
    throw Object.assign(new Error("Export count failed"), {
      ...parseLogbookError(await response.json().catch(() => null)),
      status: response.status,
    });
  }
  return (await response.json()) as LogbookExportCountResponse;
}

export function readingsExportCsvUrl(query: {
  siteId: string;
  lineId?: string;
  from?: string;
  to?: string;
}): string {
  const params = new URLSearchParams({ siteId: query.siteId });
  if (query.lineId) params.set("lineId", query.lineId);
  if (query.from) params.set("from", query.from);
  if (query.to) params.set("to", query.to);
  return `/api/logbook/admin/readings/export?${params}`;
}

export function batchQrZipUrl(siteId: string, lineId?: string, area?: string): string {
  const params = new URLSearchParams({ siteId });
  if (lineId) params.set("lineId", lineId);
  if (area) params.set("area", area);
  return `/api/logbook/admin/qr/batch?${params}`;
}

export async function createCorrectionRequest(body: CreateCorrectionRequest, signal?: AbortSignal) {
  const response = await fetch("/api/logbook/correction-requests", {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify(body),
    ...fetchInit,
    signal,
  });
  const payload = await response.json().catch(() => null);
  if (!response.ok) {
    throw Object.assign(new Error("Correction request failed"), {
      ...parseLogbookError(payload),
      status: response.status,
    });
  }
  return payload as CreateCorrectionRequestResponse;
}

export async function fetchAdminCorrectionRequests(
  query: { status?: string; siteId?: string; lineId?: string; page?: number; size?: number },
  signal?: AbortSignal,
) {
  const params = new URLSearchParams();
  if (query.status) params.set("status", query.status);
  if (query.siteId) params.set("siteId", query.siteId);
  if (query.lineId) params.set("lineId", query.lineId);
  params.set("page", String(query.page ?? 0));
  params.set("size", String(query.size ?? 50));
  const response = await fetch(`/api/logbook/admin/correction-requests?${params}`, { ...fetchInit, signal });
  const payload = await response.json().catch(() => null);
  if (!response.ok) {
    throw Object.assign(new Error("Correction queue failed"), {
      ...parseLogbookError(payload),
      status: response.status,
    });
  }
  return payload as CorrectionRequestPageResponse;
}

export async function approveCorrectionRequest(
  id: string,
  body?: ReviewCorrectionRequest,
  signal?: AbortSignal,
) {
  const response = await fetch(`/api/logbook/admin/correction-requests/${id}/approve`, {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify(body ?? {}),
    ...fetchInit,
    signal,
  });
  const payload = await response.json().catch(() => null);
  if (!response.ok) {
    throw Object.assign(new Error("Approve failed"), {
      ...parseLogbookError(payload),
      status: response.status,
    });
  }
  return payload as CorrectionRequestItem;
}

export async function rejectCorrectionRequest(
  id: string,
  body?: ReviewCorrectionRequest,
  signal?: AbortSignal,
) {
  const response = await fetch(`/api/logbook/admin/correction-requests/${id}/reject`, {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify(body ?? {}),
    ...fetchInit,
    signal,
  });
  const payload = await response.json().catch(() => null);
  if (!response.ok) {
    throw Object.assign(new Error("Reject failed"), {
      ...parseLogbookError(payload),
      status: response.status,
    });
  }
  return payload as CorrectionRequestItem;
}

export async function fetchAdminAssignments(
  query?: { siteId?: string; supervisorActorId?: string; operatorActorId?: string },
  signal?: AbortSignal,
) {
  const params = new URLSearchParams();
  if (query?.siteId) params.set("siteId", query.siteId);
  if (query?.supervisorActorId) params.set("supervisorActorId", query.supervisorActorId);
  if (query?.operatorActorId) params.set("operatorActorId", query.operatorActorId);
  const response = await fetch(`/api/logbook/admin/assignments?${params}`, { ...fetchInit, signal });
  if (!response.ok) {
    throw Object.assign(new Error("Assignments failed"), {
      ...parseLogbookError(await response.json().catch(() => null)),
      status: response.status,
    });
  }
  return (await response.json()) as OperatorSupervisorAssignmentResponse[];
}

export async function createAdminAssignment(body: CreateAssignmentRequest,
  signal?: AbortSignal,
) {
  const response = await fetch("/api/logbook/admin/assignments", {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify(body),
    ...fetchInit,
    signal,
  });
  const payload = await response.json().catch(() => null);
  if (!response.ok) {
    throw Object.assign(new Error("Create assignment failed"), {
      ...parseLogbookError(payload),
      status: response.status,
    });
  }
  return payload as OperatorSupervisorAssignmentResponse;
}

export async function deleteAdminAssignment(
  query: { operatorActorId: string; supervisorActorId: string; siteId: string },
  signal?: AbortSignal,
) {
  const params = new URLSearchParams(query);
  const response = await fetch(`/api/logbook/admin/assignments?${params}`, {
    method: "DELETE",
    ...fetchInit,
    signal,
  });
  if (response.status !== 204) {
    throw Object.assign(new Error("Delete assignment failed"), {
      ...parseLogbookError(await response.json().catch(() => null)),
      status: response.status,
    });
  }
}

export async function fetchLogbookAudit(
  query: {
    kind?: string;
    siteId?: string;
    lineId?: string;
    actorId?: string;
    from?: string;
    to?: string;
    page?: number;
    size?: number;
  },
  signal?: AbortSignal,
) {
  const params = new URLSearchParams();
  if (query.kind) params.set("kind", query.kind);
  if (query.siteId) params.set("siteId", query.siteId);
  if (query.lineId) params.set("lineId", query.lineId);
  if (query.actorId) params.set("actorId", query.actorId);
  if (query.from) params.set("from", query.from);
  if (query.to) params.set("to", query.to);
  params.set("page", String(query.page ?? 0));
  params.set("size", String(query.size ?? 50));
  const response = await fetch(`/api/logbook/admin/audit?${params}`, { ...fetchInit, signal });
  const payload = await response.json().catch(() => null);
  if (!response.ok) {
    throw Object.assign(new Error("Audit feed failed"), {
      ...parseLogbookError(payload),
      status: response.status,
    });
  }
  return payload as LogbookAuditPageResponse;
}

export async function fetchShiftTimeline(
  query: {
    siteId: string;
    lineId?: string;
    from?: string;
    to?: string;
    page?: number;
    size?: number;
  },
  signal?: AbortSignal,
): Promise<ShiftTimelinePageResponse> {
  const params = new URLSearchParams({ siteId: query.siteId });
  if (query.lineId) params.set("lineId", query.lineId);
  if (query.from) params.set("from", query.from);
  if (query.to) params.set("to", query.to);
  params.set("page", String(query.page ?? 0));
  params.set("size", String(query.size ?? 50));
  const response = await fetch(`/api/logbook/shift-timeline?${params}`, { ...fetchInit, signal });
  const payload = await response.json().catch(() => null);
  if (!response.ok) {
    throw Object.assign(new Error("Shift timeline failed"), {
      ...parseLogbookError(payload),
      status: response.status,
    });
  }
  return payload as ShiftTimelinePageResponse;
}

export async function fetchEligibleActiveTags(
  siteId: string,
  lineId: string,
  signal?: AbortSignal,
): Promise<EligibleActiveTagResponse[]> {
  const params = new URLSearchParams({ siteId, lineId });
  const response = await fetch(`/api/logbook/admin/active-tags?${params}`, { ...fetchInit, signal });
  const payload = await response.json().catch(() => null);
  if (!response.ok) {
    throw Object.assign(new Error("Active tags failed"), {
      ...parseLogbookError(payload),
      status: response.status,
    });
  }
  return payload as EligibleActiveTagResponse[];
}

export async function createParametersFromActiveTags(
  body: CreateParametersFromActiveTagsRequest,
  signal?: AbortSignal,
): Promise<CreateParametersFromActiveTagsResponse> {
  const response = await fetch("/api/logbook/admin/parameters/from-active-tags", {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify(body),
    ...fetchInit,
    signal,
  });
  const payload = await response.json().catch(() => null);
  if (!response.ok) {
    throw Object.assign(new Error("Create from active tags failed"), {
      ...parseLogbookError(payload),
      status: response.status,
    });
  }
  return payload as CreateParametersFromActiveTagsResponse;
}

export async function fetchLatestTelemetryForScope(
  siteId: string,
  lineId: string,
  signal?: AbortSignal,
): Promise<LatestTagState[]> {
  const params = new URLSearchParams({ siteId, lineId });
  const response = await fetch(`/api/telemetry/latest?${params}`, { ...fetchInit, signal });
  const payload = await response.json().catch(() => null);
  if (!response.ok) {
    throw Object.assign(new Error("Latest telemetry failed"), { status: response.status });
  }
  return payload as LatestTagState[];
}