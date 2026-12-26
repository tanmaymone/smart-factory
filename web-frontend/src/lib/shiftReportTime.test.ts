import { describe, expect, it } from "vitest";
import {
  equalNormalizedLocalTimes,
  siteLocalDateTimeToIso,
  weekdayMaskFromSelection,
} from "@/lib/shiftReportTime";

describe("SF-SR shiftReportTime", () => {
  it("converts site-local datetime to UTC ISO in IANA zone", () => {
    const iso = siteLocalDateTimeToIso("2025-06-01T06:00", "Asia/Kolkata");
    expect(iso).toBeTruthy();
    expect(iso).toMatch(/Z$/);
  });

  it("blocks equal normalized local times", () => {
    expect(equalNormalizedLocalTimes("06:00", "06:00:00")).toBe(true);
  });

  it("builds weekday mask Mon–Sun", () => {
    expect(weekdayMaskFromSelection([true, true, true, true, true, true, true])).toBe(127);
  });
});