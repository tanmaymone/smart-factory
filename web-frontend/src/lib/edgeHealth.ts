import { parseTimestamp } from "@/lib/telemetryState";
import {
  EDGE_HEALTH_STATUSES,
  type EdgeHealthState,
  type EdgeHealthStatus,
} from "@/lib/types";

const STALE_REASONS = new Set([
  "EDGE_OFFLINE",
  "EDGE_BACKOFF",
  "EDGE_SECURITY_REJECTED",
  "TAG_EXPIRED",
]);

function isEdgeHealthStatus(value: string): value is EdgeHealthStatus {
  return (EDGE_HEALTH_STATUSES as readonly string[]).includes(value);
}

function readString(value: unknown): string | null {
  return typeof value === "string" ? value : null;
}

function readNumber(value: unknown): number | null {
  return typeof value === "number" && Number.isFinite(value) ? value : null;
}

export function parseEdgeHealthState(payload: unknown): EdgeHealthState | null {
  if (payload == null || typeof payload !== "object") {
    return null;
  }
  const body = payload as Record<string, unknown>;
  const siteId = readString(body.siteId);
  const statusRaw = readString(body.status);
  if (!siteId || !statusRaw || !isEdgeHealthStatus(statusRaw)) {
    return null;
  }
  return {
    siteId,
    status: statusRaw,
    stale: body.stale === true,
    phase: readString(body.phase),
    plcConnected: body.plcConnected === true,
    appliedVersion: readNumber(body.appliedVersion),
    activeProtocol: readString(body.activeProtocol),
    endpointUrl: readString(body.endpointUrl),
    bufferedMessagesCount:
      typeof body.bufferedMessagesCount === "number" ? body.bufferedMessagesCount : 0,
    bufferMaxCapacity: readNumber(body.bufferMaxCapacity),
    bufferUtilizationPercent: readNumber(body.bufferUtilizationPercent),
    bufferDroppedCount:
      typeof body.bufferDroppedCount === "number" && Number.isFinite(body.bufferDroppedCount)
        ? body.bufferDroppedCount
        : 0,
    bufferLastDroppedAt: readString(body.bufferLastDroppedAt),
    timestamp: readString(body.timestamp),
    lastReceivedAt: readString(body.lastReceivedAt),
    heartbeatAgeMs: readNumber(body.heartbeatAgeMs),
  };
}

export function parseEdgeHealthEvent(data: string): EdgeHealthState | null {
  try {
    return parseEdgeHealthState(JSON.parse(data) as unknown);
  } catch {
    return null;
  }
}

export function pickEdgeHealthForSite(
  rows: EdgeHealthState[],
  siteId: string,
): EdgeHealthState | null {
  return rows.find((row) => row.siteId === siteId) ?? null;
}

/** Prefer the row with the newer `lastReceivedAt` when both refer to the same site. */
export function mergeEdgeHealth(
  rest: EdgeHealthState | null,
  live: EdgeHealthState | null,
): EdgeHealthState | null {
  if (!rest) {
    return live;
  }
  if (!live) {
    return rest;
  }
  if (live.siteId !== rest.siteId) {
    return live;
  }
  const restMs = parseTimestamp(rest.lastReceivedAt) ?? -1;
  const liveMs = parseTimestamp(live.lastReceivedAt) ?? -1;
  return liveMs >= restMs ? live : rest;
}

export function isStaleReason(value: string): value is import("@/lib/types").StaleReason {
  return STALE_REASONS.has(value);
}

export function edgeHealthStatusLabel(status: EdgeHealthStatus): string {
  if (status === "ONLINE") return "Edge Online";
  if (status === "IDLE") return "Edge Idle";
  if (status === "BACKOFF") return "Edge Backoff";
  if (status === "SECURITY_REJECTED") return "Security Rejected";
  if (status === "OFFLINE") return "Edge Offline";
  return "No Heartbeat";
}

export type BufferBarTone = "emerald" | "amber" | "rose";

export function bufferBarTone(percent: number | null | undefined): BufferBarTone {
  const p = percent ?? 0;
  if (p >= 80) return "rose";
  if (p >= 50) return "amber";
  return "emerald";
}

export function edgeHealthConfigTooltip(edge: EdgeHealthState): string {
  const parts: string[] = [];
  if (edge.appliedVersion != null) {
    parts.push(`Config v${edge.appliedVersion}`);
  }
  if (edge.phase) {
    parts.push(`Phase ${edge.phase}`);
  }
  if (edge.activeProtocol) {
    parts.push(edge.activeProtocol);
  }
  if (edge.endpointUrl) {
    parts.push(edge.endpointUrl);
  }
  return parts.join(" · ");
}