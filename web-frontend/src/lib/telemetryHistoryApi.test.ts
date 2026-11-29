import { describe, expect, it, vi } from "vitest";
import {
  buildTelemetryHistoryUrl,
  fetchTelemetryHistory,
  sparklineValues,
} from "@/lib/telemetryHistoryApi";

describe("SF-M45 telemetry history API", () => {
  it("builds scoped history query parameters", () => {
    const url = buildTelemetryHistoryUrl({
      siteId: "INDORE",
      lineId: "LINE-01",
      tagCode: "VALVE_201_POS",
      from: "2026-11-29T00:00:00.000Z",
      limit: 300,
    });
    expect(url).toContain("siteId=INDORE");
    expect(url).toContain("lineId=LINE-01");
    expect(url).toContain("tagCode=VALVE_201_POS");
    expect(url).toContain("limit=300");
    expect(url).toContain("from=2026-11-29");
  });

  it("returns stable error when history HTTP status is not ok", async () => {
    vi.stubGlobal(
      "fetch",
      vi.fn().mockResolvedValue({ ok: false, status: 503 }),
    );
    const result = await fetchTelemetryHistory({
      siteId: "INDORE",
      lineId: "LINE-01",
      tagCode: "VALVE_201_POS",
    });
    expect(result.ok).toBe(false);
    if (!result.ok) {
      expect(result.message).toContain("503");
    }
    vi.unstubAllGlobals();
  });

  it("extracts numeric sparkline values in order", () => {
    expect(
      sparklineValues([
        {
          time: "t1",
          siteId: "INDORE",
          lineId: "LINE-01",
          tagCode: "T",
          numericValue: 10,
          booleanValue: null,
          stringValue: null,
          quality: "GOOD",
        },
        {
          time: "t2",
          siteId: "INDORE",
          lineId: "LINE-01",
          tagCode: "T",
          numericValue: 20,
          booleanValue: null,
          stringValue: null,
          quality: "GOOD",
        },
      ]),
    ).toEqual([10, 20]);
  });
});