// @vitest-environment jsdom
import { cleanup, render, screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { LogbookExportConsole } from "@/components/logbook/LogbookExportConsole";

const fetchMock = vi.fn();
let mockRole = "ONBOARDING_ADMIN";

vi.mock("@/components/AuthProvider", () => ({
  useAuth: () => ({
    state: {
      status: "authenticated",
      user: { role: mockRole, displayName: "A", actorId: "a" },
    },
    refresh: vi.fn(),
    signOut: vi.fn(),
  }),
}));

vi.mock("next/navigation", () => ({
  useSearchParams: () => new URLSearchParams("siteId=INDORE&lineId=LINE-01"),
  useRouter: () => ({ replace: vi.fn() }),
  usePathname: () => "/logbook/export",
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

describe("SF-M55 export console", () => {
  beforeEach(() => {
    mockRole = "ONBOARDING_ADMIN";
    vi.stubGlobal("fetch", fetchMock);
    fetchMock.mockReset();
    fetchMock.mockImplementation(async (url: string) => {
      if (url.includes("/export/count")) {
        return { ok: true, json: async () => ({ count: 7, siteId: "INDORE", lineId: "LINE-01", from: "", to: "" }) };
      }
      if (url.includes("/export?")) {
        return { ok: true, blob: () => Promise.resolve(new Blob(["id"], { type: "text/csv" })) };
      }
      throw new Error(`Unexpected fetch ${url}`);
    });
    vi.spyOn(HTMLAnchorElement.prototype, "click").mockImplementation(() => {});
    vi.stubGlobal("URL", { ...URL, createObjectURL: vi.fn(() => "blob:mock"), revokeObjectURL: vi.fn() });
  });

  afterEach(() => {
    cleanup();
    vi.unstubAllGlobals();
    vi.restoreAllMocks();
  });

  it("loads count preview for admin", async () => {
    render(<LogbookExportConsole />);
    await waitFor(() => expect(screen.getByText("7")).toBeInTheDocument());
    expect(fetchMock).toHaveBeenCalledWith(expect.stringContaining("/api/logbook/admin/readings/export/count"), expect.anything());
  });

  it("rejects window over 93 days client-side", async () => {
    const user = userEvent.setup();
    render(<LogbookExportConsole />);
    await waitFor(() => expect(screen.getByText("7")).toBeInTheDocument());
    await user.click(screen.getByRole("button", { name: "custom" }));
    const inputs = document.querySelectorAll('input[type="datetime-local"]');
    await user.clear(inputs[0]!);
    await user.type(inputs[0]!, "2020-01-01T00:00");
    await user.clear(inputs[1]!);
    await user.type(inputs[1]!, "2026-01-01T00:00");
    await waitFor(() => expect(screen.getByText(/cannot exceed 93 days/i)).toBeInTheDocument());
  });

  it("triggers CSV download fetch", async () => {
    const user = userEvent.setup();
    render(<LogbookExportConsole />);
    await waitFor(() => expect(screen.getByText("7")).toBeInTheDocument());
    await user.click(screen.getByRole("button", { name: "Download CSV" }));
    await waitFor(() =>
      expect(fetchMock).toHaveBeenCalledWith(expect.stringContaining("/api/logbook/admin/readings/export?"), expect.anything()),
    );
  });
});