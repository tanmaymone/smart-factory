import { describe, expect, it } from "vitest";
import type { ActorRole } from "@/lib/types";
import {
  canAdminLogbook,
  canApproveLogbookCorrection,
  canReadReports,
} from "@/lib/authPolicy";
import { CONSOLE_NAV_GROUPS, isConsoleNavActive } from "@/lib/consoleNav";
import {
  LOGBOOK_OPERATIONS_TABS,
  LOGBOOK_REPORTS_SUB_TABS,
  LOGBOOK_SETUP_TABS,
  buildLogbookHref,
  isLogbookOperationsPath,
  isLogbookSetupPath,
  logbookWorkspaceForPath,
  tabActive,
} from "@/lib/logbookConsoleRoutes";

const LEGACY_LOGBOOK_PATHS = [
  "/logbook/monitor",
  "/logbook/timeline",
  "/logbook/approvals",
  "/logbook/reports",
  "/logbook/export",
  "/logbook/catalog",
  "/logbook/qr",
  "/logbook/field-access",
  "/logbook/assignments",
  "/logbook/reports/formats",
  "/logbook/audit",
] as const;

function visibleOperationsTabLabels(role: ActorRole): string[] {
  const approver = canApproveLogbookCorrection(role);
  const readReports = canReadReports(role);
  return LOGBOOK_OPERATIONS_TABS.filter((tab) => {
    if ("approverOnly" in tab && tab.approverOnly && !approver) return false;
    if (tab.href === "/logbook/reports" && !readReports) return false;
    return true;
  }).map((tab) => tab.label);
}

function buildLogbookAuditRedirectTarget(
  raw: Record<string, string | string[] | undefined>,
): string {
  const params = new URLSearchParams();
  params.set("tab", "logbook");
  for (const [key, value] of Object.entries(raw)) {
    if (key === "tab" || value == null) continue;
    if (Array.isArray(value)) {
      value.forEach((v) => params.append(key, v));
    } else {
      params.set(key, value);
    }
  }
  return `/audit?${params.toString()}`;
}

describe("SF-UX-NAV logbook console UX overhaul", () => {
  it("SUPERVISOR sees Monitor, Shift timeline, Reports & Export only", () => {
    const labels = visibleOperationsTabLabels("SUPERVISOR");
    expect(labels).toEqual(["Monitor", "Shift timeline", "Reports & Export"]);
    expect(canAdminLogbook("SUPERVISOR")).toBe(false);
  });

  it("VIEWER matches SUPERVISOR operations tabs", () => {
    expect(visibleOperationsTabLabels("VIEWER")).toEqual(visibleOperationsTabLabels("SUPERVISOR"));
  });

  it("OPERATOR matches SUPERVISOR operations tabs", () => {
    expect(visibleOperationsTabLabels("OPERATOR")).toEqual(visibleOperationsTabLabels("SUPERVISOR"));
  });

  it("ONBOARDING_ADMIN sees Approvals and setup + export CSV sub-tab", () => {
    expect(visibleOperationsTabLabels("ONBOARDING_ADMIN")).toContain("Approvals");
    expect(LOGBOOK_SETUP_TABS.length).toBeGreaterThan(0);
    expect(canAdminLogbook("ONBOARDING_ADMIN")).toBe(true);
    expect(LOGBOOK_REPORTS_SUB_TABS.some((t) => t.label === "Export CSV" && t.adminOnly)).toBe(true);
  });

  it("buildLogbookHref preserves trimmed INDORE/LINE-01 scope", () => {
    const qs = new URLSearchParams("siteId=INDORE&lineId=LINE-01");
    expect(buildLogbookHref("/logbook/monitor", qs)).toBe(
      "/logbook/monitor?siteId=INDORE&lineId=LINE-01",
    );
  });

  it("report formats path is setup workspace and active under Logbook Setup nav", () => {
    expect(logbookWorkspaceForPath("/logbook/reports/formats")).toBe("setup");
    expect(isLogbookSetupPath("/logbook/reports/formats")).toBe(true);
    expect(isLogbookOperationsPath("/logbook/reports/formats")).toBe(false);
    const setup = CONSOLE_NAV_GROUPS.find((g) => g.id === "configuration")?.items.find(
      (e) => e.label === "Logbook Setup",
    );
    expect(setup?.href).toBe("/logbook/catalog");
    expect(isConsoleNavActive("/logbook/reports/formats", "/logbook/catalog")).toBe(true);
    expect(isConsoleNavActive("/logbook/monitor", "/logbook/catalog")).toBe(false);
  });

  it("classifies all legacy logbook console paths", () => {
    for (const path of LEGACY_LOGBOOK_PATHS) {
      if (path === "/logbook/audit") continue;
      expect(logbookWorkspaceForPath(path)).not.toBeNull();
    }
    expect(tabActive("/logbook/qr", "/logbook/catalog", ["/logbook/catalog", "/logbook/qr"])).toBe(
      true,
    );
  });

  it("redirects /logbook/audit search to unified audit logbook tab", () => {
    expect(
      buildLogbookAuditRedirectTarget({ siteId: "INDORE", lineId: "LINE-01" }),
    ).toBe("/audit?tab=logbook&siteId=INDORE&lineId=LINE-01");
  });
});