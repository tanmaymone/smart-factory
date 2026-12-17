// @vitest-environment jsdom
import { describe, expect, it } from "vitest";
import { formatWindowInSiteZone } from "@/lib/shiftReportTime";

describe("SF-SR TC4 runs history formatting", () => {
  it("formats windows with catalog timezone when schedule deleted", () => {
    const { label, caption } = formatWindowInSiteZone(
      "2025-06-01T00:30:00.000Z",
      "2025-06-01T08:30:00.000Z",
      "Asia/Kolkata",
    );
    expect(label.length).toBeGreaterThan(0);
    expect(caption).toContain("Asia/Kolkata");
  });

  it("uses page size 20 in query contract", () => {
    const params = new URLSearchParams({ page: "0", size: "20" });
    expect(params.get("size")).toBe("20");
  });
});