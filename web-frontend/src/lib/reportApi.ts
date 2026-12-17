import type {
  AreaReportPreviewResponse,
  AreaReportRequest,
  AreaSummaryResponse,
  FormatVersionSummaryResponse,
  ReportDraftCreateRequest,
  ReportErrorResponse,
  ReportPublishRequest,
  ReportVersionResponse,
  SiteBrandingResponse,
  SiteBrandingUpdateRequest,
  LogbookAreaResponse,
} from "@/lib/reportTypes";

const fetchInit: RequestInit = { credentials: "same-origin", cache: "no-store" };

export function parseReportError(payload: unknown): ReportErrorResponse {
  if (payload == null || typeof payload !== "object") {
    return { code: "UNKNOWN", message: "Report request failed", fieldErrors: [] };
  }
  const body = payload as Partial<ReportErrorResponse>;
  return {
    code: typeof body.code === "string" ? body.code : "UNKNOWN",
    message: typeof body.message === "string" ? body.message : "Report request failed",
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

async function reportRequest<T>(input: RequestInfo, init?: RequestInit): Promise<T> {
  const response = await fetch(input, { ...fetchInit, ...init });
  const text = await response.text();
  const payload = text ? (JSON.parse(text) as unknown) : null;
  if (!response.ok) {
    const err = parseReportError(payload);
    throw new Error(`${err.code}: ${err.message}`);
  }
  return payload as T;
}

export function fetchSiteBranding(siteId: string, signal?: AbortSignal) {
  const params = new URLSearchParams({ siteId });
  return reportRequest<SiteBrandingResponse>(`/api/report/branding?${params}`, { signal });
}

export function updateSiteBranding(siteId: string, body: SiteBrandingUpdateRequest) {
  return reportRequest<SiteBrandingResponse>(`/api/report/branding/${encodeURIComponent(siteId)}`, {
    method: "PUT",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify(body),
  });
}

export function uploadSiteLogo(siteId: string, file: File) {
  const form = new FormData();
  form.append("file", file);
  return reportRequest<SiteBrandingResponse>(`/api/report/branding/${encodeURIComponent(siteId)}/logo`, {
    method: "POST",
    body: form,
  });
}

export function deleteSiteLogo(siteId: string) {
  return fetch(`/api/report/branding/${encodeURIComponent(siteId)}/logo`, { ...fetchInit, method: "DELETE" });
}

export function siteLogoUrl(siteId: string) {
  return `/api/report/branding/${encodeURIComponent(siteId)}/logo`;
}

export function listReportAreas(siteId: string, lineId: string, signal?: AbortSignal) {
  const params = new URLSearchParams({ siteId, lineId });
  return reportRequest<AreaSummaryResponse[]>(`/api/report/areas?${params}`, { signal });
}

export function previewAreaReport(body: AreaReportRequest) {
  return reportRequest<AreaReportPreviewResponse>("/api/report/area-reports/preview", {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify(body),
  });
}

export async function downloadAreaReport(body: AreaReportRequest) {
  const response = await fetch("/api/report/area-reports/download", {
    ...fetchInit,
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify(body),
  });
  if (!response.ok) {
    const text = await response.text();
    const payload = text ? (JSON.parse(text) as unknown) : null;
    const err = parseReportError(payload);
    throw new Error(`${err.code}: ${err.message}`);
  }
  return response.blob();
}

export function listFormatSummaries(siteId: string, lineId: string, areaId: string) {
  const params = new URLSearchParams({ siteId, lineId, areaId });
  return reportRequest<FormatVersionSummaryResponse[]>(`/api/report/formats?${params}`);
}

export function createFormatDraft(body: ReportDraftCreateRequest) {
  return reportRequest<ReportVersionResponse>("/api/report/formats", {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify(body),
  });
}

export function publishFormat(formatId: string, versionId: string, body: ReportPublishRequest) {
  return reportRequest<ReportVersionResponse>(
    `/api/report/formats/${formatId}/versions/${versionId}/publish`,
    {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify(body),
    },
  );
}

export function draftFromVersion(formatId: string, versionId: string) {
  return reportRequest<ReportVersionResponse>(
    `/api/report/formats/${formatId}/versions/${versionId}/draft-from`,
    { method: "POST" },
  );
}

export function createLogbookArea(siteId: string, lineId: string, name: string) {
  return reportRequest<LogbookAreaResponse>("/api/logbook/admin/areas", {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify({ siteId, lineId, name }),
  });
}

export function renameLogbookArea(siteId: string, lineId: string, areaId: string, name: string) {
  const params = new URLSearchParams({ siteId, lineId });
  return reportRequest<LogbookAreaResponse>(`/api/logbook/admin/areas/${areaId}?${params}`, {
    method: "PATCH",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify({ name }),
  });
}
