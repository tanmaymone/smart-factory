// @vitest-environment jsdom
import { cleanup, render, screen } from "@testing-library/react";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { LogbookWorkspaceNav } from "@/components/logbook/LogbookWorkspaceNav";

const fetchMock = vi.fn();

const authRole = vi.hoisted(() => ({ value: "SUPERVISOR" as import("@/lib/types").ActorRole }));

vi.mock("@/components/AuthProvider", () => ({
  useAuth: () => ({
    state: {
      status: "authenticated",
      user: { role: authRole.value, actorId: "a@x", displayName: "A" },
    },
    refresh: vi.fn(),
    signOut: vi.fn(),
  }),
}));

vi.mock("next/navigation", () => ({
  usePathname: () => "/logbook/monitor",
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

describe("SF-UX-NAV logbook workspace nav", () => {
  beforeEach(() => {
    vi.stubGlobal("fetch", fetchMock);
    fetchMock.mockReset();
  });

  afterEach(() => {
    cleanup();
    vi.unstubAllGlobals();
  });

  it("shows operations tabs for SUPERVISOR without Approvals", () => {
    render(<LogbookWorkspaceNav />);
    expect(screen.getByRole("link", { name: /Monitor/i })).toBeInTheDocument();
    expect(screen.getByRole("link", { name: /Shift timeline/i })).toBeInTheDocument();
    expect(screen.getByRole("link", { name: /Reports & Export/i })).toBeInTheDocument();
    expect(screen.queryByRole("link", { name: /Approvals/i })).not.toBeInTheDocument();
    expect(fetchMock).not.toHaveBeenCalled();
  });

  it("preserves scope query in tab hrefs", () => {
    render(<LogbookWorkspaceNav />);
    expect(screen.getByRole("link", { name: /Monitor/i })).toHaveAttribute(
      "href",
      "/logbook/monitor?siteId=INDORE&lineId=LINE-01",
    );
  });

  it("shows Approvals and fetches pending count for ONBOARDING_ADMIN", async () => {
    authRole.value = "ONBOARDING_ADMIN";
    fetchMock.mockResolvedValue({
      ok: true,
      json: async () => ({ content: [], totalElements: 4 }),
    });
    render(<LogbookWorkspaceNav />);
    expect(screen.getByRole("link", { name: /Approvals/i })).toBeInTheDocument();
    await vi.waitFor(() =>
      expect(fetchMock).toHaveBeenCalledWith(
        expect.stringContaining("/api/logbook/admin/correction-requests"),
        expect.anything(),
      ),
    );
    authRole.value = "SUPERVISOR";
  });
});