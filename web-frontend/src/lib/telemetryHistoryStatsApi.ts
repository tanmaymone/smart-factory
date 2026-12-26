import type { TelemetryStatsPayload, TrendIntervalToken } from "@/lib/trendInterval";

export type FetchTelemetryHistoryStatsInput = {
  siteId: string;
  lineId: string;
  tagCode: string;
  from: string;
  to: string;
  interval: string;
};

export function buildTelemetryHistoryStatsUrl(input: FetchTelemetryHistoryStatsInput): string {
  const params = new URLSearchParams({
    siteId: input.siteId,
    lineId: input.lineId,
    tagCode: input.tagCode,
    from: input.from,
    to: input.to,
    interval: input.interval,
  });
  return `/api/telemetry/history/stats?${params.toString()}`;
}

function numOrNull(v: unknown): number | null {
  return typeof v === "number" && Number.isFinite(v) ? v : null;
}

function parseBucket(raw: unknown): TelemetryStatsPayload["buckets"][number] | null {
  if (raw == null || typeof raw !== "object") return null;
  const row = raw as Record<string, unknown>;
  const time = typeof row.time === "string" ? row.time : null;
  if (!time) return null;
  return {
    time,
    sampleCount: typeof row.sampleCount === "number" ? row.sampleCount : 0,
    min: numOrNull(row.min),
    max: numOrNull(row.max),
    avg: numOrNull(row.avg),
    stdDev: numOrNull(row.stdDev),
    badQualityCount: typeof row.badQualityCount === "number" ? row.badQualityCount : 0,
  };
}

async function errorMessage(response: Response): Promise<string> {
  try {
    const body: unknown = await response.json();
    if (body != null && typeof body === "object" && typeof (body as { message?: string }).message === "string") {
      return (body as { message: string }).message;
    }
  } catch {
    /* ignore */
  }
  return `Trend stats request failed (${response.status})`;
}

export async function fetchTelemetryHistoryStats(
  input: FetchTelemetryHistoryStatsInput,
  signal?: AbortSignal,
): Promise<{ ok: true; stats: TelemetryStatsPayload } | { ok: false; message: string }> {
  try {
    const response = await fetch(buildTelemetryHistoryStatsUrl(input), {
      credentials: "same-origin",
      cache: "no-store",
      signal,
    });
    if (!response.ok) {
      return { ok: false, message: await errorMessage(response) };
    }
    const body: unknown = await response.json();
    if (body == null || typeof body !== "object") {
      return { ok: false, message: "Unexpected trend stats response" };
    }
    const row = body as Record<string, unknown>;
    const from = typeof row.from === "string" ? row.from : "";
    const to = typeof row.to === "string" ? row.to : "";
    const interval = typeof row.interval === "string" ? row.interval : "";
    if (!from || !to || !interval) {
      return { ok: false, message: "Unexpected trend stats response" };
    }
    const bucketsRaw = Array.isArray(row.buckets) ? row.buckets : [];
    const buckets = bucketsRaw.map(parseBucket).filter((b): b is NonNullable<typeof b> => b != null);
    return {
      ok: true,
      stats: {
        from,
        to,
        interval: interval as TrendIntervalToken,
        sampleCount: typeof row.sampleCount === "number" ? row.sampleCount : 0,
        min: numOrNull(row.min),
        minAt: typeof row.minAt === "string" ? row.minAt : null,
        max: numOrNull(row.max),
        maxAt: typeof row.maxAt === "string" ? row.maxAt : null,
        avg: numOrNull(row.avg),
        stdDev: numOrNull(row.stdDev),
        badQualityCount: typeof row.badQualityCount === "number" ? row.badQualityCount : 0,
        buckets,
      },
    };
  } catch (err) {
    if (err instanceof DOMException && err.name === "AbortError") {
      return { ok: false, message: "Request cancelled" };
    }
    return { ok: false, message: "Trend stats request failed" };
  }
}