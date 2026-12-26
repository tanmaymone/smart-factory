// @vitest-environment jsdom
import { renderHook, waitFor } from "@testing-library/react";
import { describe, expect, it, vi } from "vitest";
import { useHmiSparklineSamples } from "@/hooks/useHmiSparklineSamples";
import type { HmiElement } from "@/lib/hmiTypes";
import type { TelemetryRow } from "@/lib/types";

const fetchTelemetryHistory = vi.fn();

vi.mock("@/lib/telemetryHistoryApi", async (importOriginal) => {
  const actual = await importOriginal<typeof import("@/lib/telemetryHistoryApi")>();
  return { ...actual, fetchTelemetryHistory: (...args: unknown[]) => fetchTelemetryHistory(...args) };
});

const sparkEl: HmiElement = {
  type: "MINI_SPARKLINE",
  id: "sp",
  x: 0,
  y: 0,
  width: 160,
  height: 48,
  z: 1,
  click: { type: "NONE" },
  rules: [],
  tagCode: "TEMP_01",
  windowSec: 60,
};

function row(tagCode: string, value: number, timestamp: string): TelemetryRow {
  return {
    tagId: "1",
    tagCode,
    description: "",
    unit: "",
    deadband: null,
    registered: true,
    writable: false,
    critical: false,
    dataType: "FLOAT",
    minValue: null,
    maxValue: null,
    warningLow: null,
    warningHigh: null,
    criticalLow: null,
    criticalHigh: null,
    value,
    quality: "GOOD",
    timestamp,
    severity: "NONE",
    direction: null,
    alarmFrozen: false,
    alarmValue: null,
    alarmTimestamp: null,
    observedDataType: null,
    nodeWritable: null,
    hasSample: true,
    lifecycle: "ACTIVE",
  };
}

describe("SF-M72 useHmiSparklineSamples", () => {
  it("seeds from telemetry history then appends live samples", async () => {
    fetchTelemetryHistory.mockResolvedValue({
      ok: true,
      points: [
        {
          time: "2026-01-01T00:00:00.000Z",
          siteId: "S",
          lineId: "L",
          tagCode: "TEMP_01",
          numericValue: 1,
          booleanValue: null,
          stringValue: null,
          quality: "GOOD",
        },
        {
          time: "2026-01-01T00:00:30.000Z",
          siteId: "S",
          lineId: "L",
          tagCode: "TEMP_01",
          numericValue: 2,
          booleanValue: null,
          stringValue: null,
          quality: "GOOD",
        },
      ],
    });

    const { result, rerender } = renderHook(
      ({ rows }) =>
        useHmiSparklineSamples({
          siteId: "S",
          lineId: "L",
          elements: [sparkEl],
          rows,
        }),
      { initialProps: { rows: [] as TelemetryRow[] } },
    );

    await waitFor(() => {
      expect(result.current.get("TEMP_01")?.length).toBe(2);
    });

    rerender({ rows: [row("TEMP_01", 3, "2026-01-01T00:01:00.000Z")] });

    await waitFor(() => {
      expect(result.current.get("TEMP_01")?.length).toBe(3);
      expect(result.current.get("TEMP_01")?.[2]).toEqual({
        t: Date.parse("2026-01-01T00:01:00.000Z"),
        v: 3,
      });
    });
  });
});