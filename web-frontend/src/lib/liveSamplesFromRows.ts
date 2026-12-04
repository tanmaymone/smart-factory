import type { LatestTagState, TelemetryRow } from "@/lib/types";

export function liveSamplesFromRows(
  siteId: string,
  lineId: string,
  rows: TelemetryRow[],
): Record<string, LatestTagState> {
  const out: Record<string, LatestTagState> = {};
  for (const row of rows) {
    if (!row.timestamp) continue;
    out[row.tagCode] = {
      siteId,
      lineId,
      tagCode: row.tagCode,
      value: row.value,
      quality: row.quality,
      timestamp: row.timestamp,
      severity: row.severity,
      direction: row.direction,
      alarmFrozen: row.alarmFrozen,
      alarmValue: row.alarmValue,
      alarmTimestamp: row.alarmTimestamp,
      observedDataType: row.observedDataType,
      nodeWritable: row.nodeWritable,
      ageMs: row.ageMs ?? null,
      stale: row.stale ?? false,
      staleReason: row.staleReason ?? null,
    };
  }
  return out;
}