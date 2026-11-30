import { describe, expect, it } from "vitest";
import { CONSOLE_NAV_GROUPS, isConsoleNavActive } from "@/lib/consoleNav";

describe("SF-UX-NAV isConsoleNavActive", () => {
  it("treats Live as exact root match", () => {
    expect(isConsoleNavActive("/", "/")).toBe(true);
    expect(isConsoleNavActive("/audit", "/")).toBe(false);
  });

  it("matches nested paths for section roots", () => {
    expect(isConsoleNavActive("/registry", "/registry")).toBe(true);
    expect(isConsoleNavActive("/registry/edit", "/registry")).toBe(true);
    expect(isConsoleNavActive("/onboarding", "/registry")).toBe(false);
  });

  it("uses short Round Log label for the disabled stub", () => {
    const item = CONSOLE_NAV_GROUPS.find((g) => g.id === "operations")?.items.find(
      (entry) => entry.disabled,
    );
    expect(item?.label).toBe("Round Log");
  });
});