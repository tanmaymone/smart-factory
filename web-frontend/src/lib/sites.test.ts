import { describe, expect, it } from "vitest";
import {
  catalogForNavigation,
  isBareSiteLineParams,
  mergeCatalog,
  normalizeId,
  resolveCatalogSelection,
  resolveSelection,
  shouldSyncSiteLineUrl,
  SITE_CATALOG,
} from "@/lib/sites";

describe("SF-M17 site catalog", () => {
  it("defaults missing selection to the first catalog site and line", () => {
    const selection = resolveSelection(null, null);
    expect(selection.siteId).toBe("INDORE");
    expect(selection.lineId).toBe("LINE-01");
    const onlyPune: typeof SITE_CATALOG = [
      {
        id: "PUNE",
        name: "Pune Plant",
        timezone: "Asia/Kolkata",
        lifecycle: "ACTIVE",
        lines: [{ id: "LINE-01", name: "Reactor Line 1", lifecycle: "ACTIVE" }],
      },
    ];
    const puneFirst = resolveSelection(null, null, onlyPune);
    expect(puneFirst.siteId).toBe("PUNE");
    expect(puneFirst.lineId).toBe("LINE-01");
  });

  it("falls back to the site first line when line is unknown", () => {
    const selection = resolveSelection("PUNE", "LINE-99");
    expect(selection.siteId).toBe("PUNE");
    expect(selection.lineId).toBe("LINE-01");
  });

  it("SF-M35 leaves onboarding bare entry unscoped so step 1 register is shown", () => {
    const bare = resolveCatalogSelection("/onboarding", null, null, SITE_CATALOG);
    expect(bare.siteId).toBe("");
    expect(bare.lineId).toBe("");
    expect(bare.site).toBeNull();
    expect(isBareSiteLineParams(null, null)).toBe(true);
    expect(shouldSyncSiteLineUrl("/onboarding", null, null)).toBe(false);
    expect(resolveCatalogSelection("/registry", null, null, SITE_CATALOG).siteId).toBe("INDORE");
    expect(
      resolveCatalogSelection(
        "/onboarding",
        "PUNE",
        "LINE-01",
        SITE_CATALOG,
      ).siteId,
    ).toBe("PUNE");
  });

  it("SF-M35 keeps requested line when only a refreshed catalog has the new scope", () => {
    const indoreLines = [
      { id: "LINE-01", name: "Line 1", lifecycle: "ACTIVE" as const },
      { id: "LINE-NEW", name: "New line", lifecycle: "DRAFT" as const },
    ];
    const site = {
      id: "INDORE",
      name: "Indore",
      timezone: "Asia/Kolkata",
      lifecycle: "DRAFT" as const,
      lines: indoreLines,
    };
    const staleNav = catalogForNavigation([{ ...site, lines: [indoreLines[0]!] }]);
    const freshNav = catalogForNavigation([site]);
    expect(resolveSelection("INDORE", "LINE-NEW", staleNav).lineId).toBe("LINE-01");
    expect(resolveSelection("INDORE", "LINE-NEW", freshNav).lineId).toBe("LINE-NEW");
  });

  it("trims ids and keeps case for catalog matching", () => {
    expect(normalizeId(" indore ")).toBe("indore");
    const selection = resolveSelection("PUNE", "LINE-01");
    expect(selection.siteId).toBe("PUNE");
    expect(selection.lineId).toBe("LINE-01");
    expect(resolveSelection("pune", "LINE-01").siteId).toBe("INDORE");
  });

  it("returns null parents when catalog is empty", () => {
    const selection = resolveSelection(null, null, []);
    expect(selection.site).toBeNull();
    expect(selection.line).toBeNull();
    expect(selection.siteId).toBe("");
    expect(selection.lineId).toBe("");
  });

  it("excludes archived scopes from navigation catalog", () => {
    const merged = catalogForNavigation([
      {
        id: "OLD",
        name: "Old",
        timezone: "UTC",
        lifecycle: "ARCHIVED",
        lines: [{ id: "LINE-01", name: "L1", lifecycle: "ACTIVE" }],
      },
      {
        id: "NEW",
        name: "New",
        timezone: "UTC",
        lifecycle: "ACTIVE",
        lines: [
          { id: "LINE-A", name: "A", lifecycle: "ACTIVE" },
          { id: "LINE-Z", name: "Z", lifecycle: "ARCHIVED" },
        ],
      },
    ]);
    expect(merged.map((site) => site.id)).toEqual(["NEW"]);
    expect(merged[0]!.lines.map((line) => line.id)).toEqual(["LINE-A"]);
  });

  it("does not duplicate exact-case catalog entries", () => {
    const merged = mergeCatalog(SITE_CATALOG, [
      { siteId: "INDORE", lineId: "LINE-01" },
      { siteId: "INDORE", lineId: "LINE-03" },
    ]);
    const indore = merged.find((site) => site.id === "INDORE");
    expect(indore).toBeDefined();
    expect(merged.filter((site) => site.id === "INDORE")).toHaveLength(1);
    expect(indore!.lines.map((line) => line.id)).toEqual([
      "LINE-01",
      "LINE-02",
      "LINE-03",
    ]);
  });
});
