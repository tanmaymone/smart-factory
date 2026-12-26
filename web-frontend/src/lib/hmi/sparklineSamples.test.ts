import { describe, expect, it } from "vitest";
import {
  appendSparklineSample,
  filterSparklineWindow,
  sparklinePolylinePoints,
  sparklineTagWindows,
} from "@/lib/hmi/sparklineSamples";
import type { HmiElement } from "@/lib/hmiTypes";
import { sparklineSamplesFromHistory } from "@/lib/telemetryHistoryApi";

describe("SF-M72 sparkline samples", () => {
  it("merges tag windows across widgets", () => {
    const elements = [
      {
        type: "MINI_SPARKLINE",
        id: "a",
        tagCode: "T1",
        windowSec: 60,
        x: 0,
        y: 0,
        width: 10,
        height: 10,
        z: 0,
        click: { type: "NONE" },
        rules: [],
      },
      {
        type: "MINI_SPARKLINE",
        id: "b",
        tagCode: "T1",
        windowSec: 120,
        x: 0,
        y: 0,
        width: 10,
        height: 10,
        z: 1,
        click: { type: "NONE" },
        rules: [],
      },
    ] satisfies HmiElement[];
    expect(sparklineTagWindows(elements).get("T1")).toBe(120);
  });

  it("dedupes identical tail samples", () => {
    const base = [{ t: 1, v: 10 }];
    expect(appendSparklineSample(base, { t: 1, v: 10 })).toEqual(base);
    expect(appendSparklineSample(base, { t: 2, v: 11 })).toEqual([
      { t: 1, v: 10 },
      { t: 2, v: 11 },
    ]);
  });

  it("maps history timestamps to sparkline points", () => {
    const samples = sparklineSamplesFromHistory([
      {
        time: "2026-01-01T00:00:00.000Z",
        siteId: "S",
        lineId: "L",
        tagCode: "T",
        numericValue: 5,
        booleanValue: null,
        stringValue: null,
        quality: "GOOD",
      },
    ]);
    expect(samples).toEqual([
      { t: Date.parse("2026-01-01T00:00:00.000Z"), v: 5 },
    ]);
  });

  it("lays out polyline by time within window", () => {
    const now = 1_000_000;
    const filtered = filterSparklineWindow(
      [
        { t: now - 30_000, v: 0 },
        { t: now - 10_000, v: 10 },
      ],
      60,
      now,
    );
    const points = sparklinePolylinePoints(filtered, 100, 24);
    expect(points).toBe("0,24 100,0");
  });
});