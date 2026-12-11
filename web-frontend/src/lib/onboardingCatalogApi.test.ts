import { describe, expect, it } from "vitest";
import { resolveSelection } from "@/lib/sites";

describe("SF-M36 onboardingCatalogApi", () => {
  it("resolveSelection handles empty registry catalog", () => {
    const selection = resolveSelection("SITE-COLD", "REACTOR-01", []);
    expect(selection.site).toBeNull();
    expect(selection.siteId).toBe("SITE-COLD");
    expect(selection.lineId).toBe("REACTOR-01");
  });
});