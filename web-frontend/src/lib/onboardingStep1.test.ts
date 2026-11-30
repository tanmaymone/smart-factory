import { describe, expect, it } from "vitest";
import {
  catalogPairExists,
  defaultStep1Mode,
  lineCodeInCatalog,
  onboardingStepLabels,
  siteCodeInCatalog,
} from "@/lib/onboardingStep1";
import { SITE_CATALOG } from "@/lib/sites";

describe("SF-M35 onboardingStep1", () => {
  it("defaults to existing only when header pair is in the catalog", () => {
    expect(defaultStep1Mode(SITE_CATALOG, "INDORE", "LINE-02")).toBe("existing");
    expect(defaultStep1Mode(SITE_CATALOG, "INDORE", "LINE-99")).toBe("register");
    expect(catalogPairExists(SITE_CATALOG, "INDORE", "LINE-02")).toBe(true);
  });

  it("treats collision only for non-empty codes already in catalog", () => {
    expect(siteCodeInCatalog(SITE_CATALOG, "")).toBe(false);
    expect(siteCodeInCatalog(SITE_CATALOG, "  ")).toBe(false);
    expect(siteCodeInCatalog(SITE_CATALOG, "INDORE")).toBe(true);
    expect(lineCodeInCatalog(SITE_CATALOG, "INDORE", "")).toBe(false);
    expect(lineCodeInCatalog(SITE_CATALOG, "INDORE", "LINE-02")).toBe(true);
    expect(lineCodeInCatalog(SITE_CATALOG, "INDORE", "LINE-99")).toBe(false);
  });

  it("ends step labels with Activate and Verify", () => {
    const labels = onboardingStepLabels({ siteLabel: "Site", lineLabel: "Line" });
    expect(labels.at(-1)).toBe("Activate & Verify");
  });
});