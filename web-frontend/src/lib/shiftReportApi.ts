import {
  type ShiftRecipientResponse,
  type ShiftRecipientWriteRequest,
  type ShiftReportDryRunResponse,
  type ShiftReportErrorResponse,
  type ShiftReportRunPageResponse,
  type ShiftReportRunResponse,
  type ShiftReportTriggerRequest,
  type ShiftScheduleResponse,
  type ShiftScheduleUpdateRequest,
  type ShiftScheduleWriteRequest,
} from "@/lib/shiftReportTypes";

const fetchInit: RequestInit = { credentials: "same-origin", cache: "no-store" };

export function parseShiftReportError(payload: unknown): ShiftReportErrorResponse {
  if (payload == null || typeof payload !== "object") {
    return { code: "UNKNOWN", message: "Shift report request failed", fieldErrors: [] };
  }
  const body = payload as Partial<ShiftReportErrorResponse>;
  return {
    code: typeof body.code === "string" ? body.code : "UNKNOWN",
    message: typeof body.message === "string" ? body.message : "Shift report request failed",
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

async function shiftReportRequest<T>(path: string, init?: RequestInit): Promise<T> {
  const response = await fetch(path, { ...fetchInit, ...init });
  if (response.status === 204) {
    return undefined as T;
  }
  const payload: unknown = await response.json().catch(() => null);
  if (!response.ok) {
    throw new ShiftReportApiError(response.status, parseShiftReportError(payload));
  }
  return payload as T;
}

export function listShiftSchedules(siteId: string, lineId: string, signal?: AbortSignal) {
  const params = new URLSearchParams({ siteId, lineId });
  return shiftReportRequest<ShiftScheduleResponse[]>(`/api/shift-reports/schedules?${params}`, {
    signal,
  });
}

export function createShiftSchedule(body: ShiftScheduleWriteRequest, signal?: AbortSignal) {
  return shiftReportRequest<ShiftScheduleResponse>("/api/shift-reports/schedules", {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify(body),
    signal,
  });
}

export function updateShiftSchedule(
  scheduleId: string,
  body: ShiftScheduleUpdateRequest,
  signal?: AbortSignal,
) {
  return shiftReportRequest<ShiftScheduleResponse>(
    `/api/shift-reports/schedules/${encodeURIComponent(scheduleId)}`,
    {
      method: "PUT",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify(body),
      signal,
    },
  );
}

export function deleteShiftSchedule(scheduleId: string, signal?: AbortSignal) {
  return shiftReportRequest<void>(`/api/shift-reports/schedules/${encodeURIComponent(scheduleId)}`, {
    method: "DELETE",
    signal,
  });
}

export function listShiftRecipients(scheduleId: string, signal?: AbortSignal) {
  return shiftReportRequest<ShiftRecipientResponse[]>(
    `/api/shift-reports/schedules/${encodeURIComponent(scheduleId)}/recipients`,
    { signal },
  );
}

export function addShiftRecipient(
  scheduleId: string,
  body: ShiftRecipientWriteRequest,
  signal?: AbortSignal,
) {
  return shiftReportRequest<ShiftRecipientResponse>(
    `/api/shift-reports/schedules/${encodeURIComponent(scheduleId)}/recipients`,
    {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify(body),
      signal,
    },
  );
}

export function updateShiftRecipient(
  scheduleId: string,
  recipientId: string,
  body: ShiftRecipientWriteRequest,
  signal?: AbortSignal,
) {
  return shiftReportRequest<ShiftRecipientResponse>(
    `/api/shift-reports/schedules/${encodeURIComponent(scheduleId)}/recipients/${encodeURIComponent(recipientId)}`,
    {
      method: "PUT",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify(body),
      signal,
    },
  );
}

export function deleteShiftRecipient(
  scheduleId: string,
  recipientId: string,
  signal?: AbortSignal,
) {
  return shiftReportRequest<void>(
    `/api/shift-reports/schedules/${encodeURIComponent(scheduleId)}/recipients/${encodeURIComponent(recipientId)}`,
    { method: "DELETE", signal },
  );
}

export function dryRunShiftReport(
  scheduleId: string,
  body: ShiftReportTriggerRequest,
  signal?: AbortSignal,
) {
  return shiftReportRequest<ShiftReportDryRunResponse>(
    `/api/shift-reports/schedules/${encodeURIComponent(scheduleId)}/dry-run`,
    {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify(body),
      signal,
    },
  );
}

export function runShiftReport(
  scheduleId: string,
  body: ShiftReportTriggerRequest,
  signal?: AbortSignal,
) {
  return shiftReportRequest<ShiftReportRunResponse>(
    `/api/shift-reports/schedules/${encodeURIComponent(scheduleId)}/runs`,
    {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify(body),
      signal,
    },
  );
}

export function listShiftRuns(
  siteId: string,
  lineId: string,
  page: number,
  size: number,
  signal?: AbortSignal,
) {
  const params = new URLSearchParams({
    siteId,
    lineId,
    page: String(page),
    size: String(size),
  });
  return shiftReportRequest<ShiftReportRunPageResponse>(`/api/shift-reports/runs?${params}`, {
    signal,
  });
}

export function getShiftRun(runId: string, signal?: AbortSignal) {
  return shiftReportRequest<ShiftReportRunResponse>(
    `/api/shift-reports/runs/${encodeURIComponent(runId)}`,
    { signal },
  );
}

export class ShiftReportApiError extends Error {
  readonly status: number;
  readonly body: ShiftReportErrorResponse;
  constructor(status: number, body: ShiftReportErrorResponse) {
    super(body.message);
    this.name = "ShiftReportApiError";
    this.status = status;
    this.body = body;
  }
}