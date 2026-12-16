export type TelemetryHistoryPoint = {
  time: string;
  siteId: string;
  lineId: string;
  tagCode: string;
  numericValue: number | null;
  booleanValue: boolean | null;
  stringValue: string | null;
  quality: string | null;
};

export type FetchTelemetryHistoryInput = {
  siteId: string;
  lineId: string;
  tagCode: string;
  from?: string;
  to?: string;
  limit?: number;
};

function historyValue(point: TelemetryHistoryPoint): number | null {
  if (point.numericValue != null && Number.isFinite(point.numericValue)) {
    return point.numericValue;
  }
  if (point.booleanValue != null) {
    return point.booleanValue ? 1 : 0;
  }
  return null;
}

export function buildTelemetryHistoryUrl(input: FetchTelemetryHistoryInput): string {
  const params = new URLSearchParams({
    siteId: input.siteId,
    lineId: input.lineId,
    tagCode: input.tagCode,
  });
  if (input.from) {
    params.set("from", input.from);
  }
  if (input.to) {
    params.set("to", input.to);
  }
  if (input.limit != null) {
    params.set("limit", String(input.limit));
  }
  return `/api/telemetry/history?${params.toString()}`;
}

export async function fetchTelemetryHistory(
  input: FetchTelemetryHistoryInput,
  signal?: AbortSignal,
): Promise<{ ok: true; points: TelemetryHistoryPoint[] } | { ok: false; message: string }> {
  const url = buildTelemetryHistoryUrl(input);
  try {
    const response = await fetch(url, { credentials: "same-origin", cache: "no-store", signal });
    if (!response.ok) {
      return { ok: false, message: `History request failed (${response.status})` };
    }
    const body: unknown = await response.json();
    if (!Array.isArray(body)) {
      return { ok: false, message: "Unexpected history response" };
    }
    const points = body.map((row) => parseHistoryRow(row)).filter((row): row is TelemetryHistoryPoint => row != null);
    return { ok: true, points };
  } catch (err) {
    if (err instanceof DOMException && err.name === "AbortError") {
      return { ok: false, message: "Request cancelled" };
    }
    return { ok: false, message: "History request failed" };
  }
}

function parseHistoryRow(raw: unknown): TelemetryHistoryPoint | null {
  if (raw == null || typeof raw !== "object") {
    return null;
  }
  const row = raw as Record<string, unknown>;
  const time = typeof row.time === "string" ? row.time : null;
  const siteId = typeof row.siteId === "string" ? row.siteId : null;
  const lineId = typeof row.lineId === "string" ? row.lineId : null;
  const tagCode = typeof row.tagCode === "string" ? row.tagCode : null;
  if (!time || !siteId || !lineId || !tagCode) {
    return null;
  }
  return {
    time,
    siteId,
    lineId,
    tagCode,
    numericValue: typeof row.numericValue === "number" ? row.numericValue : null,
    booleanValue: typeof row.booleanValue === "boolean" ? row.booleanValue : null,
    stringValue: typeof row.stringValue === "string" ? row.stringValue : null,
    quality: typeof row.quality === "string" ? row.quality : null,
  };
}

export function sparklineValues(points: TelemetryHistoryPoint[]): number[] {
  const values: number[] = [];
  for (const point of points) {
    const v = historyValue(point);
    if (v != null) {
      values.push(v);
    }
  }
  return values;
}

export type SparklineSample = { t: number; v: number };

export function sparklineSamplesFromHistory(
  points: TelemetryHistoryPoint[],
): SparklineSample[] {
  const samples: SparklineSample[] = [];
  for (const point of points) {
    const v = historyValue(point);
    if (v == null) continue;
    const t = Date.parse(point.time);
    if (!Number.isFinite(t)) continue;
    samples.push({ t, v });
  }
  return samples;
}

export function defaultHistoryFromIso(hoursBack = 6): string {
  return new Date(Date.now() - hoursBack * 60 * 60 * 1000).toISOString();
}