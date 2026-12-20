import { describe, expect, it } from "vitest";
import {
  hasDemoSeedSites,
  registryDeleteConfirmEnabled,
  registryDeleteImpactSentence,
} from "@/lib/registryDeleteImpact";
import type { RegistryDeletePreview } from "@/lib/types";

const draftSitePreview: RegistryDeletePreview = {
  siteCode: "SITE-DEL",
  lineCode: null,
  lifecycle: "DRAFT",
  lineCount: 1,
  tagCount: 2,
  activeEdgeTokenCount: 0,
  edgeOnline: false,
  logbookReadingCount: 0,
  hmiScreenCount: 0,
  shiftReportScheduleCount: 0,
  recipeCount: 0,
  blockers: [],
};

describe("SF-REG-DELETE registry delete impact", () => {
  it("detects demo seed sites", () => {
    expect(hasDemoSeedSites(["INDORE", "SITE-A"])).toBe(true);
    expect(hasDemoSeedSites(["SITE-A"])).toBe(false);
  });

  it("builds site delete impact copy", () => {
    const text = registryDeleteImpactSentence(draftSitePreview, "site");
    expect(text).toContain("SITE-DEL");
    expect(text).toContain("telemetry");
  });

  it("blocks confirm when blockers exist or typed code mismatches", () => {
    expect(registryDeleteConfirmEnabled(draftSitePreview, "SITE-DEL", "SITE-DEL")).toBe(true);
    expect(registryDeleteConfirmEnabled(draftSitePreview, "wrong", "SITE-DEL")).toBe(false);
    expect(
      registryDeleteConfirmEnabled(
        { ...draftSitePreview, blockers: ["REGISTRY_NOT_DRAFT"] },
        "SITE-DEL",
        "SITE-DEL",
      ),
    ).toBe(false);
  });
});