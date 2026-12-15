import { describe, expect, it, vi } from "vitest";
import { buildTelemetryHistoryStatsUrl, fetchTelemetryHistoryStats } from "@/lib/telemetryHistoryStatsApi";

describe("SF-M45 telemetry history stats API", () => {
  it("builds stats query parameters", () => {
    const url = buildTelemetryHistoryStatsUrl({
      siteId: "INDORE",
      lineId: "LINE-01",
      tagCode: "REACTOR_TEMP_C",
      from: "2026-11-29T00:00:00.000Z",
      to: "2026-11-29T06:00:00.000Z",
      interval: "1m",
    });
    expect(url).toContain("/api/telemetry/history/stats");
    expect(url).toContain("interval=1m");
  });

  it("parses stats payload", async () => {
    vi.stubGlobal(
      "fetch",
      vi.fn().mockResolvedValue({
        ok: true,
        json: async () => ({
          from: "2026-11-29T00:00:00.000Z",
          to: "2026-11-29T01:00:00.000Z",
          interval: "1m",
          sampleCount: 2,
          min: 10,
          minAt: "2026-11-29T00:00:00.000Z",
          max: 20,
          maxAt: "2026-11-29T00:01:00.000Z",
          avg: 15,
          stdDev: 5,
          badQualityCount: 0,
          buckets: [
            {
              time: "2026-11-29T00:00:00.000Z",
              sampleCount: 1,
              min: 10,
              max: 10,
              avg: 10,
              stdDev: null,
              badQualityCount: 0,
            },
            {
              time: "2026-11-29T00:01:00.000Z",
              sampleCount: 1,
              min: 20,
              max: 20,
              avg: 20,
              stdDev: null,
              badQualityCount: 0,
            },
          ],
        }),
      }),
    );
    const result = await fetchTelemetryHistoryStats({
      siteId: "INDORE",
      lineId: "LINE-01",
      tagCode: "REACTOR_TEMP_C",
      from: "2026-11-29T00:00:00.000Z",
      to: "2026-11-29T01:00:00.000Z",
      interval: "1m",
    });
    expect(result.ok).toBe(true);
    if (result.ok) {
      expect(result.stats.sampleCount).toBe(2);
      expect(result.stats.min).toBe(10);
      expect(result.stats.badQualityCount).toBe(0);
      expect(result.stats.buckets).toHaveLength(2);
    }
    vi.unstubAllGlobals();
  });
});