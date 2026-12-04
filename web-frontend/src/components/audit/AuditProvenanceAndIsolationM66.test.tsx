// @vitest-environment jsdom
import { cleanup, render, screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { AuditConsole } from "@/components/AuditConsole";
import { ConsoleSidebar } from "@/components/ConsoleSidebar";
import { auditOriginLabel } from "@/lib/auditUi";
import { nextAuditPageOnFilterChange } from "@/lib/commands";

const fetchMock = vi.fn();

vi.mock("@/components/AuthProvider", () => ({
  useAuth: () => ({
    state: {
      status: "authenticated",
      user: { role: "SUPERVISOR", displayName: "S", actorId: "s@x" },
    },
    refresh: vi.fn(),
    signOut: vi.fn(),
  }),
}));

vi.mock("next/navigation", () => ({
  useSearchParams: () => new URLSearchParams("siteId=INDORE&lineId=LINE-01"),
  useRouter: () => ({ replace: vi.fn() }),
  usePathname: () => "/audit",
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
    sites: [],
  }),
}));

vi.mock("@/lib/telemetryStreamHub", () => ({
  subscribeTelemetryStream: () => () => {},
}));

describe("SF-M66-04 audit provenance", () => {
  beforeEach(() => {
    vi.stubGlobal("fetch", fetchMock);
    fetchMock.mockReset();
    fetchMock.mockResolvedValue({
      ok: true,
      json: async () => ({
        items: [
          {
            commandId: "c-ai",
            siteId: "INDORE",
            lineId: "LINE-01",
            tagCode: "MV1",
            requestedValue: "50",
            previousValue: "40",
            requestedBy: "op",
            reason: "ai",
            status: "APPLIED",
            rejectionReason: null,
            appliedValue: "50",
            createdAt: "2026-01-01",
            ackedAt: "2026-01-01",
            originType: "AI_ASSISTED",
            batchRunId: "b1",
            proposalId: null,
            aiSuggestionId: "s1",
          },
        ],
        page: 0,
        size: 25,
        totalElements: 1,
        totalPages: 1,
      }),
    });
  });

  afterEach(() => cleanup());

  it("SF-M66-04 maps origin labels", () => {
    expect(auditOriginLabel("AI_ASSISTED")).toBe("AI-Assisted");
    expect(auditOriginLabel("RECIPE_PROPOSED")).toBe("Recipe Proposed");
  });

  it("SF-M66-04 resets page when origin filter changes", () => {
    expect(nextAuditPageOnFilterChange({ page: 3 }, { page: 3, originType: "AI_ASSISTED" })).toBe(0);
    expect(nextAuditPageOnFilterChange({ page: 3 }, { page: 3, status: "APPLIED" })).toBe(0);
    expect(nextAuditPageOnFilterChange({ page: 3 }, { page: 3 })).toBe(3);
  });

  it("SF-M66-04 renders provenance badge on audit row", async () => {
    render(<AuditConsole />);
    expect(await screen.findByText("AI-Assisted")).toBeTruthy();
  });

  it("SF-M66-04 sidebar preserves siteId and lineId for batches/recipes", () => {
    render(<ConsoleSidebar />);
    const batches = screen.getByRole("link", { name: "Batches" });
    expect(batches.getAttribute("href")).toContain("siteId=INDORE");
    expect(batches.getAttribute("href")).toContain("lineId=LINE-01");
    const recipes = screen.getByRole("link", { name: "Recipes" });
    expect(recipes.getAttribute("href")).toContain("siteId=INDORE");
  });
});