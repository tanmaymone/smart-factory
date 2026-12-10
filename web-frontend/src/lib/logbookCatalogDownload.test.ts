import { describe, expect, it } from "vitest";
import { catalogExportUrl, catalogTemplateUrl } from "@/lib/logbookApi";

describe("SF-M51 catalog download URLs", () => {
  it("builds template and export paths for same-origin navigation", () => {
    expect(catalogTemplateUrl()).toBe("/api/logbook/admin/catalog/template");
    expect(catalogExportUrl("HOWRAH", "LINE-01")).toBe(
      "/api/logbook/admin/catalog/export?siteId=HOWRAH&lineId=LINE-01",
    );
  });
});