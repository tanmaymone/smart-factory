import { describe, expect, it } from "vitest";
import { isRegistryLive } from "@/lib/registryLiveness";

describe("isRegistryLive fail-closed", () => {
  it("requires all three ACTIVE; missing parent lifecycle is not live", () => {
    expect(
      isRegistryLive({
        siteLifecycle: undefined,
        lineLifecycle: "ACTIVE",
        tagLifecycle: "ACTIVE",
      }),
    ).toBe(false);
    expect(
      isRegistryLive({
        siteLifecycle: "ACTIVE",
        lineLifecycle: undefined,
        tagLifecycle: "ACTIVE",
      }),
    ).toBe(false);
    expect(
      isRegistryLive({
        siteLifecycle: "ACTIVE",
        lineLifecycle: "ACTIVE",
        tagLifecycle: "DRAFT",
      }),
    ).toBe(false);
    expect(
      isRegistryLive({
        siteLifecycle: "ACTIVE",
        lineLifecycle: "ACTIVE",
        tagLifecycle: "ACTIVE",
      }),
    ).toBe(true);
  });
});