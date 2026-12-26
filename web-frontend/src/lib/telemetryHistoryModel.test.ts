import { describe, expect, it } from "vitest";
import {
  displayUnit,
  isTelemetryAnomaly,
  coarsenIntervalForSpan,
  minuteWindowFromSlot,
  presetWindow,
  rawPointsToBuckets,
  resolveBrushWindow,
  resolveHeaderPill,
  slotForInstant,
  toTelemetryCsv,
} from "@/lib/telemetryHistoryModel";
import { focusSlotForExtremum } from "@/components/telemetry/TelemetryHistoryKpis";

describe("SF-M45 telemetryHistoryModel", () => {
  it("presetWindow maps 24h and 7d intervals", () => {
    const now = Date.parse("2026-12-15T12:00:00.000Z");
    expect(presetWindow("24h", now).interval).toBe("5m");
    expect(presetWindow("7d", now).interval).toBe("15m");
    expect(presetWindow("15m", now).interval).toBe("1m");
  });

  it("displayUnit normalises Celcius", () => {
    expect(displayUnit("Celcius")).toBe("°C");
  });

  it("coarsenIntervalForSpan widens only when the window exceeds 1000 buckets", () => {
    expect(coarsenIntervalForSpan("1m", 2 * 60 * 60_000)).toBe("1m");
    expect(coarsenIntervalForSpan("1m", 7 * 24 * 60 * 60_000)).toBe("15m");
  });

  it("minuteWindowFromSlot spans one minute from a 1m slot", () => {
    const w = minuteWindowFromSlot("2026-12-15T10:35:00.000Z");
    expect(w.from).toBe("2026-12-15T10:35:00.000Z");
    expect(w.to).toBe("2026-12-15T10:36:00.000Z");
  });

  it("resolveBrushWindow maps single 1m bucket to positive span", () => {
    const w = resolveBrushWindow(
      [0, 0],
      ["2026-12-15T05:00:00.000Z"],
      { kind: "buckets", intervalMs: 60_000 },
    );
    expect(w?.from).toBe("2026-12-15T05:00:00.000Z");
    expect(w?.to).toBe("2026-12-15T05:01:00.000Z");
  });

  it("joins Jackson Z and toISO Z slot strings", () => {
    expect(slotForInstant("2026-12-15T10:01:00Z", 60_000)).toBe("2026-12-15T10:01:00.000Z");
  });

  it("isTelemetryAnomaly uses inclusive alarms and strict engineering bounds", () => {
    const bucket = {
      time: "t",
      sampleCount: 1,
      min: 175,
      max: 175,
      avg: 175,
      stdDev: null,
      badQualityCount: 0,
    };
    const summary = { avg: 100, stdDev: 10 };
    expect(
      isTelemetryAnomaly(bucket, summary, {
        warningLow: null,
        warningHigh: 175,
        criticalLow: null,
        criticalHigh: null,
        minValue: 0,
        maxValue: 175,
      }),
    ).toBe(true);
    expect(
      isTelemetryAnomaly(
        { ...bucket, max: 175, min: 0, avg: 100 },
        { avg: 100, stdDev: null },
        {
          warningLow: null,
          warningHigh: 200,
          criticalLow: null,
          criticalHigh: null,
          minValue: 0,
          maxValue: 175,
        },
      ),
    ).toBe(false);
    expect(
      isTelemetryAnomaly(
        { ...bucket, min: 50, max: 100, avg: 75 },
        summary,
        {
          warningLow: 50,
          warningHigh: null,
          criticalLow: null,
          criticalHigh: null,
          minValue: null,
          maxValue: null,
        },
      ),
    ).toBe(true);
  });

  it("resolveBrushWindow clamps out-of-range coords", () => {
    const slots = ["2026-12-15T05:00:00.000Z", "2026-12-15T05:01:00.000Z", "2026-12-15T05:02:00.000Z"];
    const w = resolveBrushWindow([-1, 5], slots, { kind: "buckets", intervalMs: 60_000 });
    expect(w?.from).toBe(slots[0]);
    expect(w?.to).toBe("2026-12-15T05:03:00.000Z");
  });

  it("resolveHeaderPill prioritises severity then degraded signals", () => {
    expect(resolveHeaderPill({ severity: "CRITICAL", quality: "GOOD", stale: false }).label).toBe(
      "CRIT",
    );
    expect(resolveHeaderPill({ severity: "WARNING", quality: "GOOD", stale: false }).label).toBe(
      "WARN",
    );
    expect(resolveHeaderPill({ severity: "NONE", quality: "BAD", stale: false }).tone).toBe(
      "degraded",
    );
    expect(resolveHeaderPill({ severity: "NONE", quality: null, stale: false }).label).toBe(
      "NO DATA",
    );
    expect(resolveHeaderPill({ severity: "NONE", quality: "GOOD", stale: false }).label).toBe("OK");
  });

  it("focusSlotForExtremum normalises Jackson Z to slot grid", () => {
    const slot = focusSlotForExtremum(
      {
        from: "",
        to: "",
        interval: "1m",
        sampleCount: 1,
        min: 1,
        minAt: "2026-12-15T10:00:00Z",
        max: 2,
        maxAt: "2026-12-15T10:01:00Z",
        avg: 1.5,
        stdDev: null,
        badQualityCount: 0,
        buckets: [],
      },
      "max",
    );
    expect(slot).toBe("2026-12-15T10:01:00.000Z");
  });

  it("rawPointsToBuckets retains untyped BAD null and skips boolean", () => {
    const rows = rawPointsToBuckets([
      {
        time: "2026-12-15T10:00:00Z",
        siteId: "S",
        lineId: "L",
        tagCode: "T",
        numericValue: null,
        booleanValue: null,
        stringValue: null,
        quality: "BAD",
      },
      {
        time: "2026-12-15T10:00:01Z",
        siteId: "S",
        lineId: "L",
        tagCode: "T",
        numericValue: null,
        booleanValue: true,
        stringValue: null,
        quality: "GOOD",
      },
    ]);
    expect(rows).toHaveLength(1);
    expect(rows[0]?.badQualityCount).toBe(1);
    expect(rows[0]?.sampleCount).toBe(0);
  });

  it("toTelemetryCsv neutralises formula prefix on time cells only", () => {
    const csv = toTelemetryCsv([
      {
        time: "=evil",
        sampleCount: 1,
        min: -1,
        max: 1,
        avg: 0,
        stdDev: -0.5,
        badQualityCount: 0,
      },
    ]);
    expect(csv).toContain("'=evil");
    expect(csv).toContain("-0.5");
  });
});