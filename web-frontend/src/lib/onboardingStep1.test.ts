import { describe, expect, it } from "vitest";
import {
  canCreateLineRegister,
  canEnterLineRegisterDetails,
  catalogPairExists,
  defaultStep1Mode,
  lineCodeInCatalog,
  onboardingStepLabels,
  REGISTER_NEW_SITE,
  siteCodeInCatalog,
} from "@/lib/onboardingStep1";
import { SITE_CATALOG } from "@/lib/sites";

describe("SF-M35 onboardingStep1", () => {
  it("defaults step 1 to register new scope", () => {
    expect(defaultStep1Mode(SITE_CATALOG, "INDORE", "LINE-02")).toBe("register");
    expect(defaultStep1Mode(SITE_CATALOG, "INDORE", "LINE-99")).toBe("register");
    expect(catalogPairExists(SITE_CATALOG, "INDORE", "LINE-02")).toBe(true);
  });

  it("gates line register fields until a site parent is defined", () => {
    expect(
      canEnterLineRegisterDetails(SITE_CATALOG, REGISTER_NEW_SITE, { siteCode: "", siteName: "" }),
    ).toBe(false);
    expect(
      canEnterLineRegisterDetails(SITE_CATALOG, REGISTER_NEW_SITE, {
        siteCode: "NEW-PLANT",
        siteName: "",
      }),
    ).toBe(true);
    expect(canEnterLineRegisterDetails(SITE_CATALOG, "INDORE", { siteCode: "", siteName: "" })).toBe(
      true,
    );
    expect(
      canCreateLineRegister(SITE_CATALOG, REGISTER_NEW_SITE, "NEW-PLANT", "LINE-01"),
    ).toBe(false);
    expect(canCreateLineRegister(SITE_CATALOG, "INDORE", "", "LINE-99")).toBe(true);
  });

  it("treats collision only for non-empty codes already in catalog", () => {
    expect(siteCodeInCatalog(SITE_CATALOG, "")).toBe(false);
    expect(siteCodeInCatalog(SITE_CATALOG, "  ")).toBe(false);
    expect(siteCodeInCatalog(SITE_CATALOG, "INDORE")).toBe(true);
    expect(lineCodeInCatalog(SITE_CATALOG, "INDORE", "")).toBe(false);
    expect(lineCodeInCatalog(SITE_CATALOG, "INDORE", "LINE-02")).toBe(true);
    expect(lineCodeInCatalog(SITE_CATALOG, "INDORE", "LINE-99")).toBe(false);
  });

  it("ends step labels with Endpoint only after site and line", () => {
    const labels = onboardingStepLabels({ siteLabel: "Site", lineLabel: "Line" });
    expect(labels).toHaveLength(2);
    expect(labels.at(-1)).toBe("Endpoint");
  });
});