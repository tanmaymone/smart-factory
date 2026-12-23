import { describe, expect, it } from "vitest";
import { logbookQrBatchHint } from "@/lib/logbookAreaLabels";

describe("SF-UX logbook QR labels", () => {
  it("includes concrete lineId in batch hint", () => {
    const hint = logbookQrBatchHint({ siteLabel: "Site", lineLabel: "Line" }, "LINE-01");
    expect(hint).toContain("LINE-01");
    expect(hint).toContain("equipment_id.png");
  });
});