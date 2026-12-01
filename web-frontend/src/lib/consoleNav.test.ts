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

  it("highlights logbook sub-routes from monitor nav item", () => {
    expect(isConsoleNavActive("/logbook/catalog", "/logbook/monitor")).toBe(true);
    expect(isConsoleNavActive("/round", "/logbook/monitor")).toBe(false);
  });
});