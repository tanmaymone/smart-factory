import type { DiscrepancySuppressedReason, LinkedTelemetryView } from "@/lib/logbookTypes";

export type ClientDiscrepancyResult = {
  discrepancyFlag: boolean;
  discrepancySuppressedReason: DiscrepancySuppressedReason;
};

function parseFiniteManual(text: string): number | null {
  const trimmed = text.trim();
  if (!trimmed) return null;
  const n = Number(trimmed);
  return Number.isFinite(n) ? n : null;
}

function liveNumericFromValue(value: unknown): number | null {
  if (typeof value === "number" && Number.isFinite(value)) return value;
  return null;
}

export function evaluateClientDiscrepancy(
  manualValueText: string,
  discrepancyDelta: number | null | undefined,
  live: Pick<
    LinkedTelemetryView,
    "liveValue" | "liveNumericValue" | "liveQuality" | "stale"
  > | null,
): ClientDiscrepancyResult {
  const delta = discrepancyDelta ?? null;
  if (delta == null || !Number.isFinite(delta) || delta <= 0) {
    return { discrepancyFlag: false, discrepancySuppressedReason: "NO_THRESHOLD" };
  }
  if (live == null) {
    return { discrepancyFlag: false, discrepancySuppressedReason: "LIVE_UNAVAILABLE" };
  }
  const liveNumeric =
    live.liveNumericValue ?? liveNumericFromValue(live.liveValue);
  if (live.liveValue == null && live.liveQuality == null && liveNumeric == null) {
    return { discrepancyFlag: false, discrepancySuppressedReason: "LIVE_UNAVAILABLE" };
  }
  if (live.stale) {
    return { discrepancyFlag: false, discrepancySuppressedReason: "TELEMETRY_STALE" };
  }
  const quality = live.liveQuality?.trim();
  if (!quality || quality.toUpperCase() !== "GOOD") {
    return { discrepancyFlag: false, discrepancySuppressedReason: "QUALITY_NOT_GOOD" };
  }
  if (liveNumeric == null || !Number.isFinite(liveNumeric)) {
    return { discrepancyFlag: false, discrepancySuppressedReason: "LIVE_NON_NUMERIC" };
  }
  const manualNumeric = parseFiniteManual(manualValueText);
  if (manualNumeric == null) {
    return { discrepancyFlag: false, discrepancySuppressedReason: "MANUAL_VALUE_MISSING" };
  }
  const flag = Math.abs(manualNumeric - liveNumeric) > delta;
  return { discrepancyFlag: flag, discrepancySuppressedReason: null };
}

export function formatStaleReasonLabel(staleReason: string | null | undefined): string | null {
  if (!staleReason) return null;
  return staleReason.replaceAll("_", " ");
}