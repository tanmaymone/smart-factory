// @vitest-environment jsdom
import { cleanup, render, screen } from "@testing-library/react";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { LogbookCatalogConsole } from "@/components/logbook/LogbookCatalogConsole";
import { LogbookQrConsole } from "@/components/logbook/LogbookQrConsole";
import { LogbookFieldAccessConsole } from "@/components/logbook/LogbookFieldAccessConsole";
import { LogbookExportConsole } from "@/components/logbook/LogbookExportConsole";
import { LogbookApprovalsConsole } from "@/components/logbook/LogbookApprovalsConsole";
import { LogbookAssignmentsConsole } from "@/components/logbook/LogbookAssignmentsConsole";
import { LogbookAuditConsole } from "@/components/logbook/LogbookAuditConsole";
import { LogbookShiftTimelineConsole } from "@/components/logbook/LogbookShiftTimelineConsole";

const fetchMock = vi.fn();

vi.mock("@/components/AuthProvider", () => ({
  useAuth: () => ({
    state: { status: "authenticated", user: { role: "VIEWER", displayName: "V", actorId: "v" } },
    refresh: vi.fn(),
    signOut: vi.fn(),
  }),
}));

vi.mock("next/navigation", () => ({
  usePathname: () => "/logbook/timeline",
  useSearchParams: () => new URLSearchParams("siteId=INDORE&lineId=LINE-01"),
}));

vi.mock("@/hooks/useRegistryCatalogSelection", () => ({
  useRegistryCatalogSelection: () => ({
    selection: { siteId: "INDORE", lineId: "LINE-01" },
    catalog: [],
    catalogLoading: false,
    catalogError: null,
    hasValidLineSelection: true,
    replaceSelection: vi.fn(),
    refreshCatalog: vi.fn(),
  }),
}));

describe("SF-M54-04 console logbook admin gating", () => {
  beforeEach(() => {
    vi.stubGlobal("fetch", fetchMock);
    fetchMock.mockReset();
  });

  afterEach(() => {
    cleanup();
    vi.unstubAllGlobals();
  });

  it.each([
    ["catalog", LogbookCatalogConsole, "catalog"],
    ["qr", LogbookQrConsole, "QR assets"],
    ["field-access", LogbookFieldAccessConsole, "Field access"],
    ["export", LogbookExportConsole, "readings export"],
    ["approvals", LogbookApprovalsConsole, "Correction approvals"],
    ["assignments", LogbookAssignmentsConsole, "Operator assignments"],
    ["audit", LogbookAuditConsole, "Logbook audit"],
  ])("denies VIEWER on %s without admin API calls", (_name, Component) => {
    render(<Component />);
    expect(screen.getByText(/Admin access required/i)).toBeInTheDocument();
    expect(fetchMock).not.toHaveBeenCalled();
  });

  it("allows VIEWER on shift timeline page shell", () => {
    fetchMock.mockResolvedValue({
      ok: true,
      json: async () => ({
        siteId: "INDORE",
        lineId: "LINE-01",
        from: new Date().toISOString(),
        to: new Date().toISOString(),
        page: 0,
        size: 50,
        totalElements: 0,
        totalPages: 0,
        items: [],
      }),
    });
    render(<LogbookShiftTimelineConsole />);
    expect(screen.getByRole("heading", { name: /Shift timeline/i })).toBeInTheDocument();
    expect(screen.queryByText(/Admin access required/i)).not.toBeInTheDocument();
  });
});