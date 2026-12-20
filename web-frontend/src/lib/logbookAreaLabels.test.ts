import { describe, expect, it } from "vitest";
import { logbookAreaWord, logbookQrBatchHint } from "@/lib/logbookAreaLabels";

describe("SF-UX logbook area labels", () => {
  it("keeps Area when lineLabel is Line", () => {
    expect(logbookAreaWord({ lineLabel: "Line", lineId: "LINE-01" })).toBe("Area");
  });

  it("uses Zone when lineLabel is Area", () => {
    expect(logbookAreaWord({ lineLabel: "Area", lineId: "LINE-01" })).toBe("Zone");
  });

  it("uses Zone when line name contains AREA token", () => {
    expect(
      logbookAreaWord({ lineLabel: "Line", lineName: "MIXING AREA", lineId: "LINE-01" }),
    ).toBe("Zone");
  });

  it("uses Section when lineLabel is Zone", () => {
    expect(logbookAreaWord({ lineLabel: "Zone", lineId: "LINE-01" })).toBe("Section");
  });

  it("includes concrete lineId in batch hint", () => {
    const hint = logbookQrBatchHint({ siteLabel: "Site", lineLabel: "Line" }, "LINE-01");
    expect(hint).toContain("LINE-01");
  });
});