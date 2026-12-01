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
  LogbookParameterResponse,
  ReadingHistoryPageResponse,
  ReadingSeriesResponse,
  SubmitRoundReadingsRequest,
  SubmitRoundReadingsResponse,
  UpdateLogbookParameterRequest,
  WebAuthnRegisterOptionsResponse,
  WebAuthnRegisterVerifyRequest,
} from "@/lib/logbookTypes";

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
  query: { qrToken: string; parameterId: string; limit?: number },
  signal?: AbortSignal,
): Promise<ReadingSeriesResponse> {
  const params = new URLSearchParams({
    qrToken: query.qrToken,
    parameterId: query.parameterId,
    limit: String(query.limit ?? 500),
  });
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

export function batchQrZipUrl(siteId: string, lineId?: string, area?: string): string {
  const params = new URLSearchParams({ siteId });
  if (lineId) params.set("lineId", lineId);
  if (area) params.set("area", area);
  return `/api/logbook/admin/qr/batch?${params}`;
}