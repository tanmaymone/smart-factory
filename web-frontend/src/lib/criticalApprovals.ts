import { parseCommandError } from "@/lib/commands";
import type {
  CommandErrorResponse,
  CriticalWritePageResponse,
  CriticalWriteSummary,
} from "@/lib/types";

export type CriticalWriteQuery = {
  siteId: string;
  lineId: string;
  page?: number;
  size?: number;
};

export function buildCriticalWriteQuery(query: CriticalWriteQuery): string {
  const params = new URLSearchParams();
  params.set("siteId", query.siteId);
  params.set("lineId", query.lineId);
  if (query.page != null) params.set("page", String(query.page));
  if (query.size != null) params.set("size", String(query.size));
  return params.toString();
}

export async function fetchCriticalWriteApprovals(
  query: CriticalWriteQuery,
  signal?: AbortSignal,
): Promise<
  | { ok: true; page: CriticalWritePageResponse }
  | { ok: false; status: number; error: CommandErrorResponse }
> {
  const qs = buildCriticalWriteQuery(query);
  const response = await fetch(`/api/commands/approvals?${qs}`, {
    credentials: "same-origin",
    cache: "no-store",
    signal,
  });
  const payload: unknown = await response.json().catch(() => null);
  if (response.ok) {
    return { ok: true, page: payload as CriticalWritePageResponse };
  }
  return {
    ok: false,
    status: response.status,
    error: parseCommandError(payload),
  };
}

export async function approveCriticalWrite(
  id: string,
): Promise<
  | { ok: true; status: number; body: unknown }
  | { ok: false; status: number; error: CommandErrorResponse }
> {
  const response = await fetch(`/api/commands/approvals/${id}/approve`, {
    method: "POST",
    credentials: "same-origin",
    cache: "no-store",
  });
  const payload: unknown = await response.json().catch(() => null);
  if (response.status === 202) {
    return { ok: true, status: response.status, body: payload };
  }
  return {
    ok: false,
    status: response.status,
    error: parseCommandError(payload),
  };
}

export async function rejectCriticalWrite(
  id: string,
  reason: string,
): Promise<
  | { ok: true; body: unknown }
  | { ok: false; status: number; error: CommandErrorResponse }
> {
  const response = await fetch(`/api/commands/approvals/${id}/reject`, {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    credentials: "same-origin",
    cache: "no-store",
    body: JSON.stringify({ reason }),
  });
  const payload: unknown = await response.json().catch(() => null);
  if (response.ok) {
    return { ok: true, body: payload };
  }
  return {
    ok: false,
    status: response.status,
    error: parseCommandError(payload),
  };
}

export function patchCriticalWriteRow(
  rows: CriticalWriteSummary[],
  event: {
    approvalRequestId: string;
    status: string;
    reviewedBy: string | null;
    commandId: string | null;
    rejectionReason: string | null;
  },
): CriticalWriteSummary[] | null {
  const index = rows.findIndex((row) => row.id === event.approvalRequestId);
  if (index < 0) {
    return null;
  }
  const next = [...rows];
  const row = next[index];
  next[index] = {
    ...row,
    status: event.status,
    reviewedBy: event.reviewedBy,
    commandId: event.commandId,
    reviewNote: event.rejectionReason ?? row.reviewNote,
  };
  return next;
}