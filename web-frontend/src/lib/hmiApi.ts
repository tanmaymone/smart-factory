import {
  HmiApiError,
  type HmiBackgroundRemoveResponse,
  type HmiBackgroundResponse,
  type HmiDraftCreateRequest,
  type HmiDraftUpdateRequest,
  type HmiErrorResponse,
  type HmiPublishRequest,
  type HmiRuntimeResponse,
  type HmiScreenCreateRequest,
  type HmiScreenPatchRequest,
  type HmiScreenResponse,
  type HmiVersionResponse,
} from "@/lib/hmiTypes";

const fetchInit: RequestInit = { credentials: "same-origin", cache: "no-store" };

export function parseHmiError(payload: unknown): HmiErrorResponse {
  if (payload == null || typeof payload !== "object") {
    return { code: "UNKNOWN", message: "HMI request failed", fieldErrors: [] };
  }
  const body = payload as Partial<HmiErrorResponse>;
  return {
    code: typeof body.code === "string" ? body.code : "UNKNOWN",
    message: typeof body.message === "string" ? body.message : "HMI request failed",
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

async function hmiRequest<T>(path: string, init?: RequestInit): Promise<T> {
  const response = await fetch(path, { ...fetchInit, ...init });
  if (response.status === 204) {
    return undefined as T;
  }
  const payload: unknown = await response.json().catch(() => null);
  if (!response.ok) {
    const body = parseHmiError(payload);
    throw new HmiApiError(response.status, body);
  }
  return payload as T;
}

export function listHmiScreens(siteId: string, lineId: string, signal?: AbortSignal) {
  const params = new URLSearchParams({ siteId, lineId });
  return hmiRequest<HmiScreenResponse[]>(`/api/hmi/screens?${params}`, { signal });
}

export function createHmiScreen(body: HmiScreenCreateRequest, signal?: AbortSignal) {
  return hmiRequest<HmiScreenResponse>("/api/hmi/screens", {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify(body),
    signal,
  });
}

export function patchHmiScreen(
  screenId: string,
  body: HmiScreenPatchRequest,
  signal?: AbortSignal,
) {
  return hmiRequest<HmiScreenResponse>(`/api/hmi/screens/${screenId}`, {
    method: "PATCH",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify(body),
    signal,
  });
}

export function deleteHmiScreen(screenId: string, signal?: AbortSignal) {
  return hmiRequest<void>(`/api/hmi/screens/${screenId}`, { method: "DELETE", signal });
}

export function fetchHmiRuntime(
  siteId: string,
  lineId: string,
  screenCode?: string | null,
  signal?: AbortSignal,
) {
  const params = new URLSearchParams({ siteId, lineId });
  if (screenCode) {
    params.set("screenCode", screenCode);
  }
  return hmiRequest<HmiRuntimeResponse>(`/api/hmi/runtime?${params}`, { signal });
}

export function listHmiVersions(screenId: string, signal?: AbortSignal) {
  return hmiRequest<HmiVersionResponse[]>(`/api/hmi/screens/${screenId}/versions`, { signal });
}

export function createHmiDraft(
  screenId: string,
  body?: HmiDraftCreateRequest | null,
  signal?: AbortSignal,
) {
  const hasBody = body != null;
  return hmiRequest<HmiVersionResponse>(`/api/hmi/screens/${screenId}/versions`, {
    method: "POST",
    headers: hasBody ? { "Content-Type": "application/json" } : undefined,
    body: hasBody ? JSON.stringify(body) : undefined,
    signal,
  });
}

export function getHmiVersion(screenId: string, versionId: string, signal?: AbortSignal) {
  return hmiRequest<HmiVersionResponse>(
    `/api/hmi/screens/${screenId}/versions/${versionId}`,
    { signal },
  );
}

export function updateHmiDraft(
  screenId: string,
  versionId: string,
  body: HmiDraftUpdateRequest,
  signal?: AbortSignal,
) {
  return hmiRequest<HmiVersionResponse>(
    `/api/hmi/screens/${screenId}/versions/${versionId}`,
    {
      method: "PUT",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify(body),
      signal,
    },
  );
}

export function forkHmiVersion(screenId: string, versionId: string, signal?: AbortSignal) {
  return hmiRequest<HmiVersionResponse>(
    `/api/hmi/screens/${screenId}/versions/${versionId}/fork`,
    { method: "POST", signal },
  );
}

export function republishHmiArchivedVersion(
  screenId: string,
  versionId: string,
  signal?: AbortSignal,
) {
  return hmiRequest<HmiVersionResponse>(
    `/api/hmi/screens/${screenId}/versions/${versionId}/republish`,
    { method: "POST", signal },
  );
}

export function deleteHmiVersion(screenId: string, versionId: string, signal?: AbortSignal) {
  return hmiRequest<void>(`/api/hmi/screens/${screenId}/versions/${versionId}`, {
    method: "DELETE",
    signal,
  });
}

export function publishHmiVersion(
  screenId: string,
  versionId: string,
  body: HmiPublishRequest,
  signal?: AbortSignal,
) {
  return hmiRequest<HmiVersionResponse>(
    `/api/hmi/screens/${screenId}/versions/${versionId}/publish`,
    {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify(body),
      signal,
    },
  );
}

export function uploadHmiBackground(
  screenId: string,
  versionId: string,
  file: File,
  expectedRevision: number,
  signal?: AbortSignal,
) {
  const form = new FormData();
  form.append("file", file);
  const params = new URLSearchParams({ expectedRevision: String(expectedRevision) });
  return hmiRequest<HmiBackgroundResponse>(
    `/api/hmi/screens/${screenId}/versions/${versionId}/background?${params}`,
    { method: "POST", body: form, signal },
  );
}

export function removeHmiBackground(
  screenId: string,
  versionId: string,
  expectedRevision: number,
  signal?: AbortSignal,
) {
  const params = new URLSearchParams({ expectedRevision: String(expectedRevision) });
  return hmiRequest<HmiBackgroundRemoveResponse>(
    `/api/hmi/screens/${screenId}/versions/${versionId}/background?${params}`,
    { method: "DELETE", signal },
  );
}

export function hmiBackgroundUrl(
  screenId: string,
  versionId: string,
  revision: number,
): string {
  return `/api/hmi/screens/${screenId}/versions/${versionId}/background?rev=${revision}`;
}