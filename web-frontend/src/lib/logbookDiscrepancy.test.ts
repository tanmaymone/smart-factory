import { describe, expect, it } from "vitest";
import { evaluateClientDiscrepancy } from "@/lib/logbookDiscrepancy";

describe("SF-M57 logbookDiscrepancy", () => {
  it("flags when manual exceeds delta against good live numeric", () => {
    const result = evaluateClientDiscrepancy("15", 2, {
      liveValue: 10,
      liveNumericValue: 10,
      liveQuality: "GOOD",
      stale: false,
    });
    expect(result.discrepancyFlag).toBe(true);
    expect(result.discrepancySuppressedReason).toBeNull();
  });

  it("suppresses when stale", () => {
    const result = evaluateClientDiscrepancy("15", 2, {
      liveValue: 10,
      liveNumericValue: 10,
      liveQuality: "GOOD",
      stale: true,
    });
    expect(result.discrepancyFlag).toBe(false);
    expect(result.discrepancySuppressedReason).toBe("TELEMETRY_STALE");
  });
});