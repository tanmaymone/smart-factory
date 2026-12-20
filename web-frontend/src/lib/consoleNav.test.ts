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

  it("links Round logbook to monitor path", () => {
    const item = CONSOLE_NAV_GROUPS.find((g) => g.id === "operations")?.items.find(
      (entry) => entry.label === "Round logbook",
    );
    expect(item?.href).toBe("/logbook/monitor");
    expect(item?.disabled).toBeFalsy();
  });

  it("highlights operations logbook routes from Round logbook nav item only", () => {
    expect(isConsoleNavActive("/logbook/monitor", "/logbook/monitor")).toBe(true);
    expect(isConsoleNavActive("/logbook/timeline", "/logbook/monitor")).toBe(true);
    expect(isConsoleNavActive("/logbook/catalog", "/logbook/monitor")).toBe(false);
    expect(isConsoleNavActive("/logbook/catalog", "/logbook/catalog")).toBe(true);
    expect(isConsoleNavActive("/round", "/logbook/monitor")).toBe(false);
  });

  it("SF-M42 includes Access nav for onboarding admin only", () => {
    const config = CONSOLE_NAV_GROUPS.find((g) => g.id === "configuration")?.items ?? [];
    const access = config.find((e) => e.href === "/access");
    expect(access?.label).toBe("Access");
    expect(access?.adminOnly).toBe(true);
    expect(isConsoleNavActive("/access", "/access")).toBe(true);
  });

  it("SF-SR includes Shift reports in Operations without adminOnly", () => {
    const operations = CONSOLE_NAV_GROUPS.find((g) => g.id === "operations")?.items ?? [];
    const item = operations.find((e) => e.href === "/shift-reports");
    expect(item?.label).toBe("Shift reports");
    expect(item?.adminOnly).toBeFalsy();
    expect(isConsoleNavActive("/shift-reports/runs", "/shift-reports")).toBe(true);
  });

  it("SF-M6R includes Recipes in configuration", () => {
    const config = CONSOLE_NAV_GROUPS.find((g) => g.id === "configuration")?.items ?? [];
    expect(config.some((e) => e.href === "/recipes" && e.label === "Recipes")).toBe(true);
    expect(isConsoleNavActive("/recipes", "/recipes")).toBe(true);
  });
});