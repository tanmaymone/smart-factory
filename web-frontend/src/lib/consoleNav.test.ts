import { describe, expect, it } from "vitest";
import { isConsoleNavActive } from "@/lib/consoleNav";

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
});