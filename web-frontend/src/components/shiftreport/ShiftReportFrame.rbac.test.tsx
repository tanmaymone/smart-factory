// @vitest-environment jsdom
import { render, screen } from "@testing-library/react";
import { afterEach, describe, expect, it, vi } from "vitest";
import { ShiftReportSubnav } from "@/components/shiftreport/ShiftReportSubnav";

let mockRole = "VIEWER";

vi.mock("@/components/AuthProvider", () => ({
  useAuth: () => ({
    state: {
      status: "authenticated",
      user: { role: mockRole, displayName: "V", actorId: "v" },
    },
    refresh: vi.fn(),
    signOut: vi.fn(),
  }),
}));

vi.mock("next/navigation", () => ({
  useSearchParams: () => new URLSearchParams("siteId=INDORE&lineId=LINE-01"),
  useRouter: () => ({ replace: vi.fn() }),
  usePathname: () => "/shift-reports",
}));

vi.mock("@/hooks/useRegistryCatalogSelection", () => ({
  useRegistryCatalogSelection: () => ({
    selection: { siteId: "INDORE", lineId: "LINE-01" },
    catalog: [{ id: "INDORE", timezone: "Asia/Kolkata", lines: [{ id: "LINE-01" }] }],
    catalogLoading: false,
    catalogError: false,
    hasValidLineSelection: true,
    refreshCatalog: vi.fn(),
    replaceSelection: vi.fn(),
  }),
}));

describe("SF-SR TC1 subnav scope", () => {
  afterEach(() => {
    mockRole = "VIEWER";
  });

  it("preserves siteId and lineId on subnav links", () => {
    render(<ShiftReportSubnav />);
    const schedules = screen.getByRole("link", { name: "Schedules" });
    expect(schedules.getAttribute("href")).toBe(
      "/shift-reports?siteId=INDORE&lineId=LINE-01",
    );
    const runs = screen.getByRole("link", { name: "Runs" });
    expect(runs.getAttribute("href")).toBe(
      "/shift-reports/runs?siteId=INDORE&lineId=LINE-01",
    );
  });
});