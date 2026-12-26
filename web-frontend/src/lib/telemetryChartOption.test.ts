import { describe, expect, it } from "vitest";
import { buildTelemetryChartOption } from "@/lib/telemetryChartOption";
import { slotForInstant } from "@/lib/telemetryHistoryModel";
import { intervalToMs } from "@/lib/trendInterval";
import type { TelemetryStatsPayload } from "@/lib/trendInterval";

describe("SF-M45 telemetryChartOption", () => {
  const bounds = {
    warningLow: null,
    warningHigh: 175,
    criticalLow: null,
    criticalHigh: 190,
    minValue: null,
    maxValue: null,
  };

  it("builds gap array and dual xAxis for quality bands", () => {
    const stats: TelemetryStatsPayload = {
      from: "2026-12-15T00:00:00.000Z",
      to: "2026-12-15T00:03:00.000Z",
      interval: "1m",
      sampleCount: 2,
      min: 10,
      minAt: "2026-12-15T00:00:00Z",
      max: 12,
      maxAt: "2026-12-15T00:02:00Z",
      avg: 11,
      stdDev: 1,
      badQualityCount: 2,
      buckets: [
        {
          time: "2026-12-15T00:00:00Z",
          sampleCount: 1,
          min: 10,
          max: 10,
          avg: 10,
          stdDev: null,
          badQualityCount: 2,
        },
        {
          time: "2026-12-15T00:02:00Z",
          sampleCount: 1,
          min: 12,
          max: 12,
          avg: 12,
          stdDev: null,
          badQualityCount: 0,
        },
      ],
    };
    const option = buildTelemetryChartOption({
      view: { kind: "buckets", stats },
      layers: { avg: true, envelope: true, sigma: true, limits: true },
      focusedSlot: null,
      bounds,
      unit: "°C",
    });
    const xAxis = option.xAxis as { type: string; min?: number; max?: number; data?: string[] }[];
    expect(xAxis).toHaveLength(2);
    expect(xAxis[0]?.data).toEqual([
      "2026-12-15T00:00:00.000Z",
      "2026-12-15T00:01:00.000Z",
      "2026-12-15T00:02:00.000Z",
    ]);
    expect(xAxis[1]?.type).toBe("value");
    expect(xAxis[1]?.min).toBe(-0.5);
    expect(xAxis[1]?.max).toBe(2.5);
    const avgSeries = (option.series as { name?: string; data?: unknown[] }[]).find(
      (s) => s.name === "avg",
    );
    expect(avgSeries?.data).toEqual([10, null, 12]);
    const qualitySeries = (option.series as {
      name?: string;
      xAxisIndex?: number;
      markArea?: { data: unknown[] };
    }[]).find((s) => s.name === "quality-bands");
    expect(qualitySeries?.xAxisIndex).toBe(1);
    expect(qualitySeries?.markArea?.data?.length).toBeGreaterThan(0);
    const limitSeries = (option.series as { name?: string; xAxisIndex?: number; markLine?: { data: { yAxis: number }[] } }[]).find(
      (s) => s.name === "limit-lines",
    );
    expect(limitSeries?.xAxisIndex).toBe(0);
    const limits = limitSeries?.markLine?.data?.map((d) => d.yAxis) ?? [];
    expect(limits).toContain(175);
    expect(limits).toContain(190);
    const avgOnly = (option.series as { name?: string; connectNulls?: boolean; markArea?: unknown }[]).find(
      (s) => s.name === "avg",
    );
    expect(avgOnly?.connectNulls).toBe(false);
    expect(avgOnly?.markArea).toBeUndefined();
    const enveloped = (option.series as { name?: string; stackStrategy?: string }[]).find(
      (s) => s.name === "envelope-base",
    );
    expect(enveloped?.stackStrategy).toBe("all");
  });

  it("snaps min markPoint to bucket slot and omits avg when layer off", () => {
    const stats: TelemetryStatsPayload = {
      from: "2026-12-15T00:00:00.000Z",
      to: "2026-12-15T00:03:00.000Z",
      interval: "1m",
      sampleCount: 1,
      min: 9,
      minAt: "2026-12-15T00:02:10Z",
      max: 12,
      maxAt: null,
      avg: 10,
      stdDev: null,
      badQualityCount: 0,
      buckets: [
        {
          time: "2026-12-15T00:02:00Z",
          sampleCount: 1,
          min: 9,
          max: 12,
          avg: 10,
          stdDev: null,
          badQualityCount: 0,
        },
      ],
    };
    const slot = slotForInstant(stats.minAt!, intervalToMs("1m"));
    const option = buildTelemetryChartOption({
      view: { kind: "buckets", stats },
      layers: { avg: true, envelope: false, sigma: false, limits: true },
      focusedSlot: null,
      bounds,
      unit: "",
    });
    const names = (option.series as { name?: string }[]).map((s) => s.name);
    expect(names).toContain("limit-lines");
    expect(names).toContain("quality-bands");
    const avgSeries = (option.series as { name?: string; markPoint?: { data: { coord: unknown[] }[] } }[]).find(
      (s) => s.name === "avg",
    );
    expect(avgSeries?.markPoint?.data?.[0]?.coord?.[0]).toBe(slot);
    const offAvg = buildTelemetryChartOption({
      view: { kind: "buckets", stats },
      layers: { avg: false, envelope: false, sigma: false, limits: true },
      focusedSlot: null,
      bounds,
      unit: "",
    });
    const offNames = (offAvg.series as { name?: string }[]).map((s) => s.name);
    expect(offNames).not.toContain("avg");
    expect(offNames).toContain("limit-lines");
  });

  it("omits envelope when layer disabled", () => {
    const stats: TelemetryStatsPayload = {
      from: "2026-12-15T00:00:00.000Z",
      to: "2026-12-15T00:02:00.000Z",
      interval: "1m",
      sampleCount: 1,
      min: -5,
      minAt: null,
      max: 1,
      maxAt: null,
      avg: 0,
      stdDev: 2,
      badQualityCount: 0,
      buckets: [
        {
          time: "2026-12-15T00:00:00Z",
          sampleCount: 1,
          min: -5,
          max: 1,
          avg: 0,
          stdDev: 2,
          badQualityCount: 0,
        },
      ],
    };
    const option = buildTelemetryChartOption({
      view: { kind: "buckets", stats },
      layers: { avg: true, envelope: false, sigma: true, limits: false },
      focusedSlot: null,
      bounds,
      unit: "",
    });
    const names = (option.series as { name?: string }[]).map((s) => s.name);
    expect(names).not.toContain("envelope-base");
    expect(names).not.toContain("limit-lines");
  });
});