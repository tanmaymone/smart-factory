// @vitest-environment jsdom
import { describe, expect, it, vi } from "vitest";
import { equalNormalizedLocalTimes, toLocalTimeSeconds } from "@/lib/shiftReportTime";

describe("SF-SR TC2 schedule form helpers", () => {
  it("never treats equal times as valid client-side", () => {
    expect(equalNormalizedLocalTimes("06:00", "06:00")).toBe(true);
  });

  it("serializes local times with seconds for API", () => {
    expect(toLocalTimeSeconds("06:00")).toBe("06:00:00");
    expect(toLocalTimeSeconds("06:00:00")).toBe("06:00:00");
  });

  it("blocks fetch when times equal (guard used by form)", () => {
    const shouldPost = !equalNormalizedLocalTimes("08:00", "08:00");
    expect(shouldPost).toBe(false);
    vi.fn();
  });
});