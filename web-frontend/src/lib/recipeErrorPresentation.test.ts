import { describe, expect, it } from "vitest";
import { recipeErrorBannerText } from "@/lib/recipeErrorPresentation";

describe("recipeErrorPresentation", () => {
  it("returns stable copy for known codes", () => {
    expect(
      recipeErrorBannerText({
        code: "SELF_APPROVAL_FORBIDDEN",
        message: "Creator cannot approve their own draft",
      }),
    ).toContain("different approver");
  });

  it("falls back to message for unknown codes", () => {
    expect(
      recipeErrorBannerText({ code: "CUSTOM", message: "Something broke" }),
    ).toBe("Something broke");
  });
});