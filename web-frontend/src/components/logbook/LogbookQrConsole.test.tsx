// @vitest-environment jsdom
import { cleanup, render, screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { LogbookQrConsole } from "@/components/logbook/LogbookQrConsole";

const fetchMock = vi.fn();

vi.mock("@/components/AuthProvider", () => ({
  useAuth: () => ({
    state: {
      status: "authenticated",
      user: { role: "ONBOARDING_ADMIN", displayName: "A", actorId: "a" },
    },
    refresh: vi.fn(),
    signOut: vi.fn(),
  }),
}));

vi.mock("next/navigation", () => ({
  useSearchParams: () => new URLSearchParams("siteId=INDORE&lineId=LINE-01"),
  useRouter: () => ({ replace: vi.fn() }),
  usePathname: () => "/logbook/qr",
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

function equipment(id: string, businessId: string, areaName: string | null) {
  return {
    id,
    siteId: "INDORE",
    lineId: "LINE-01",
    areaId: areaName ? `area-${areaName}` : null,
    areaName,
    siteName: "Indore",
    lineName: "Line 1",
    businessId,
    qrToken: `tok-${id}`,
    qrUrl: `https://sf.local/round/scan/tok-${id}`,
    active: true,
    createdAt: "2026-01-01T00:00:00Z",
    updatedAt: "2026-01-01T00:00:00Z",
    parameters: [],
  };
}

describe("SF-M54 QR console", () => {
  beforeEach(() => {
    vi.stubGlobal("fetch", fetchMock);
    fetchMock.mockReset();
    fetchMock.mockImplementation(async (url: string) => {
      if (String(url).includes("/admin/correction-requests")) {
        return { ok: true, json: async () => ({ content: [], totalElements: 0 }) };
      }
      if (String(url).includes("/admin/equipment")) {
        return {
          ok: true,
          json: async () => [equipment("eq-1", "EQ-1", "Boiler"), equipment("eq-2", "EQ-2", "Cooling")],
        };
      }
      if (String(url).includes("/admin/qr/batch")) {
        return {
          ok: true,
          headers: { get: () => 'attachment; filename="qr-indore-line-01.zip"' },
          blob: async () => new Blob(["PK"], { type: "application/zip" }),
        };
      }
      if (String(url).includes(".png")) {
        return {
          ok: true,
          headers: { get: () => 'inline; filename="qr-EQ-1.png"' },
          blob: async () => new Blob(["png"], { type: "image/png" }),
        };
      }
      throw new Error(`Unexpected fetch ${url}`);
    });
    vi.spyOn(HTMLAnchorElement.prototype, "click").mockImplementation(() => {});
    vi.stubGlobal("URL", {
      ...URL,
      createObjectURL: vi.fn(() => "blob:qr"),
      revokeObjectURL: vi.fn(),
    });
  });

  afterEach(() => {
    cleanup();
    vi.unstubAllGlobals();
    vi.restoreAllMocks();
  });

  it("groups equipment by area and saves the area ZIP", async () => {
    const user = userEvent.setup();
    render(<LogbookQrConsole />);
    expect((await screen.findAllByText("EQ-1")).length).toBeGreaterThan(0);
    expect(screen.getAllByText("Boiler").length).toBeGreaterThan(0);
    expect(screen.getAllByText("Cooling").length).toBeGreaterThan(0);

    await user.selectOptions(screen.getByRole("combobox", { name: "Area" }), "Boiler");
    expect(screen.queryByText("EQ-2")).not.toBeInTheDocument();

    await user.click(screen.getByRole("button", { name: "Download ZIP" }));
    await waitFor(() =>
      expect(fetchMock).toHaveBeenCalledWith(
        expect.stringContaining("/api/logbook/admin/qr/batch?"),
        expect.anything(),
      ),
    );
    const zipCall = fetchMock.mock.calls.find((call) => String(call[0]).includes("/qr/batch"));
    expect(String(zipCall?.[0])).toContain("area=Boiler");
    expect(HTMLAnchorElement.prototype.click).toHaveBeenCalled();
    expect(URL.revokeObjectURL).not.toHaveBeenCalled();
  });

  it("saves a single PNG through a blob download", async () => {
    const user = userEvent.setup();
    render(<LogbookQrConsole />);
    expect((await screen.findAllByText("EQ-1")).length).toBeGreaterThan(0);
    const pngButtons = screen.getAllByRole("button", { name: "PNG" });
    await user.click(pngButtons[0]!);
    await waitFor(() =>
      expect(fetchMock).toHaveBeenCalledWith("/api/logbook/admin/qr/eq-1.png", expect.anything()),
    );
    expect(HTMLAnchorElement.prototype.click).toHaveBeenCalled();
  });
});
