// @vitest-environment jsdom
import { act, cleanup, render, renderHook, screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { HmiRuntime } from "@/components/hmi/HmiRuntime";
import { useHmiStudioEditor } from "@/hooks/useHmiStudioEditor";
import { HmiApiError } from "@/lib/hmiTypes";

vi.mock("@/lib/streamSession", () => ({
  connectTelemetryStream: vi.fn(() => ({ abort: vi.fn() })),
}));
vi.mock("@/lib/telemetryStreamHub", () => ({
  subscribeTelemetryStream: vi.fn(() => () => undefined),
  setTelemetryStreamScope: vi.fn(),
}));
vi.mock("@/components/TelemetryStreamProvider", () => ({
  useConsoleStreamStatus: () => "live",
}));

const useAuthMock = vi.fn();

vi.mock("@/components/AuthProvider", () => ({
  useAuth: () => useAuthMock(),
}));

vi.mock("next/navigation", () => ({
  useSearchParams: () => new URLSearchParams("siteId=INDORE&lineId=LINE-01"),
  useRouter: () => ({ replace: vi.fn() }),
}));

const { activeSites } = vi.hoisted(() => ({
  activeSites: [
    {
      id: "INDORE",
      name: "Indore",
      timezone: "Asia/Kolkata",
      lifecycle: "ACTIVE" as const,
      lines: [{ id: "LINE-01", name: "Line", lifecycle: "ACTIVE" as const }],
    },
  ],
}));

vi.mock("@/hooks/useSiteLineSelection", () => ({
  useSiteLineSelection: () => ({
    selection: { siteId: "INDORE", lineId: "LINE-01" },
    catalog: activeSites,
    catalogLoading: false,
    catalogError: false,
    hasValidLineSelection: true,
    replaceSelection: vi.fn(),
    refreshCatalog: vi.fn(),
    sites: activeSites,
    clearSelection: vi.fn(),
    advanceAfterScopeDelete: vi.fn(),
    patchSiteEntityLabels: vi.fn(),
  }),
}));

vi.mock("@/hooks/useEdgeHealth", () => ({
  useEdgeHealth: () => ({
    siteId: "INDORE",
    status: "ONLINE",
    lastSeenAt: "2026-01-01T00:00:00Z",
  }),
}));

const { submitCommand } = vi.hoisted(() => ({
  submitCommand: vi.fn(),
}));

const fetchMock = vi.fn();

vi.mock("@/lib/commands", async (importOriginal) => {
  const mod = await importOriginal<typeof import("@/lib/commands")>();
  return { ...mod, submitCommand };
});

const {
  updateHmiDraft,
  publishHmiVersion,
  listHmiVersionsStudio,
  getHmiVersionStudio,
} = vi.hoisted(() => ({
  updateHmiDraft: vi.fn(),
  publishHmiVersion: vi.fn(),
  listHmiVersionsStudio: vi.fn(),
  getHmiVersionStudio: vi.fn(),
}));

const { baseRuntime } = vi.hoisted(() => {
  const baseRuntime = {
  screen: {
    id: "scr-1",
    screenCode: "MAIN",
    name: "Main",
    isDefault: true,
    siteId: "INDORE",
    lineId: "LINE-01",
    ownerActorId: "a",
    createdAt: "2026-01-01T00:00:00Z",
    updatedAt: "2026-01-01T00:00:00Z",
    publishedVersionNumber: 1,
  },
  version: {
    id: "ver-1",
    screenId: "scr-1",
    versionNumber: 1,
    status: "PUBLISHED",
    revision: 1,
    canvasWidth: 400,
    canvasHeight: 300,
    hasBackground: false,
    backgroundContentType: null,
    elements: [
      {
        type: "ACTION_BUTTON",
        id: "btn1",
        x: 10,
        y: 10,
        width: 80,
        height: 36,
        z: 1,
        click: { type: "OPEN_WRITE_MODAL", tagCode: "SP-1", presetValue: 40 },
        rules: [],
        label: "Set",
      },
    ],
    referencedTagCodes: ["SP-1"],
    configHash: null,
    ownerActorId: "a",
    createdBy: "a",
    publishedBy: "a",
    createdAt: "2026-01-01T00:00:00Z",
    publishedAt: "2026-01-01T00:00:00Z",
  },
  tags: [],
};
  return { baseRuntime };
});

vi.mock("@/lib/hmiApi", async (importOriginal) => {
  const mod = await importOriginal<typeof import("@/lib/hmiApi")>();
  return {
    ...mod,
    fetchHmiRuntime: vi.fn(() => Promise.resolve(baseRuntime)),
    listHmiScreens: vi.fn(() =>
      Promise.resolve([
        {
          id: baseRuntime.screen.id,
          siteId: baseRuntime.screen.siteId,
          lineId: baseRuntime.screen.lineId,
          screenCode: baseRuntime.screen.screenCode,
          name: baseRuntime.screen.name,
          isDefault: baseRuntime.screen.isDefault,
          ownerActorId: baseRuntime.screen.ownerActorId,
          createdAt: baseRuntime.screen.createdAt,
          updatedAt: baseRuntime.screen.updatedAt,
          publishedVersionNumber: 1,
        },
      ]),
    ),
    updateHmiDraft,
    publishHmiVersion,
    listHmiVersions: listHmiVersionsStudio,
    getHmiVersion: getHmiVersionStudio,
  };
});

const studioDraft = {
  id: "v-draft",
  screenId: "scr-1",
  versionNumber: 2,
  status: "DRAFT" as const,
  revision: 3,
  canvasWidth: 1280,
  canvasHeight: 720,
  hasBackground: false,
  backgroundContentType: null,
  elements: [
    {
      type: "SYMBOL" as const,
      id: "sym1",
      x: 10,
      y: 10,
      width: 64,
      height: 64,
      z: 1,
      click: { type: "NONE" as const },
      rules: [],
      symbolKey: "GARBAGE_KEY",
      tagCode: null,
      strokeWidth: 2,
      rotationDeg: 0,
      triangleVerts: null,
    },
  ],
  referencedTagCodes: [],
  configHash: null,
  ownerActorId: "a",
  createdBy: "a",
  publishedBy: null,
  createdAt: "2026-01-01T00:00:00Z",
  publishedAt: null,
};

describe("SF-M72-02", () => {
  beforeEach(() => {
    useAuthMock.mockReturnValue({
      state: {
        status: "authenticated",
        user: { role: "OPERATOR", actorId: "op@x", displayName: "Operator" },
      },
      refresh: vi.fn(),
    });
    submitCommand.mockReset();
    vi.stubGlobal("fetch", fetchMock);
    fetchMock.mockImplementation((url: string, init?: RequestInit) => {
      if (init?.method === "POST" && url.includes("/api/commands")) {
        return Promise.resolve({
          status: 202,
          ok: true,
          json: async () => ({ commandId: "c1", status: "VALIDATED_DISPATCHED" }),
        });
      }
      if (url.includes("/api/telemetry/latest")) {
        return Promise.resolve({
          ok: true,
          json: async () => [
            {
              siteId: "INDORE",
              lineId: "LINE-01",
              tagCode: "SP-1",
              value: 10,
              quality: "GOOD",
              stale: false,
              hasSample: true,
            },
          ],
        });
      }
      if (url.includes("/api/registry/tags")) {
        return Promise.resolve({
          ok: true,
          json: async () => [
            {
              id: "tid",
              siteId: "INDORE",
              lineId: "LINE-01",
              tagCode: "SP-1",
              description: "SP",
              protocol: "OPC_UA",
              endpointUrl: "x",
              externalAddress: "x",
              dataType: "FLOAT",
              unit: null,
              writable: true,
              minValue: 0,
              maxValue: 100,
              deadband: 0,
              warningLow: null,
              warningHigh: null,
              criticalLow: null,
              criticalHigh: null,
              interlockRuleKey: null,
              critical: false,
              lifecycle: "ACTIVE",
            },
          ],
        });
      }
      if (url.includes("/api/telemetry/alarms")) {
        return Promise.resolve({ ok: true, json: async () => [] });
      }
      if (url.includes("/api/telemetry/edge-status")) {
        return Promise.resolve({ ok: true, json: async () => [] });
      }
      return Promise.resolve({ ok: true, json: async () => [] });
    });
  });

  afterEach(() => {
    cleanup();
    vi.unstubAllGlobals();
  });

  it("opens WriteCommandModal without POST on click", async () => {
    const user = userEvent.setup();
    render(<HmiRuntime />);
    await waitFor(() => expect(screen.getByRole("button", { name: "Set" })).toBeInTheDocument());
    await user.click(screen.getByRole("button", { name: "Set" }));
    await waitFor(() =>
      expect(screen.getByPlaceholderText(/Why is this write required/i)).toBeInTheDocument(),
    );
    expect(
      fetchMock.mock.calls.some(([url, init]) => init?.method === "POST" && url.includes("/api/commands")),
    ).toBe(false);
    expect(submitCommand).not.toHaveBeenCalled();
  });

  it("submits governed write through submitCommand only after confirm", async () => {
    const user = userEvent.setup();
    submitCommand.mockResolvedValueOnce({
      ok: true,
      response: { commandId: "c1", status: "VALIDATED_DISPATCHED" },
    });
    render(<HmiRuntime />);
    await waitFor(() => expect(screen.getByRole("button", { name: "Set" })).toBeInTheDocument());
    await user.click(screen.getByRole("button", { name: "Set" }));
    await waitFor(() =>
      expect(screen.getByPlaceholderText(/Why is this write required/i)).toBeInTheDocument(),
    );
    expect(submitCommand).not.toHaveBeenCalled();
    await user.type(screen.getByPlaceholderText(/Why is this write required/i), "Tune loop");
    await user.click(screen.getByRole("checkbox"));
    await user.click(screen.getByRole("button", { name: "Submit command" }));
    await waitFor(() => expect(submitCommand).toHaveBeenCalledTimes(1));
    expect(submitCommand.mock.calls[0]?.[0]).toMatchObject({
      siteId: "INDORE",
      lineId: "LINE-01",
      tagCode: "SP-1",
    });
  });

  it("blocks VIEWER write affordance", async () => {
    useAuthMock.mockReturnValue({
      state: {
        status: "authenticated",
        user: { role: "VIEWER", actorId: "v@x", displayName: "Viewer" },
      },
      refresh: vi.fn(),
    });
    render(<HmiRuntime />);
    await waitFor(() => expect(screen.getByRole("button", { name: "Set" })).toBeDisabled());
  });
});

describe("SF-M72-02 studio governance", () => {
  beforeEach(() => {
    updateHmiDraft.mockReset();
    publishHmiVersion.mockReset();
    listHmiVersionsStudio.mockReset();
    getHmiVersionStudio.mockReset();
    listHmiVersionsStudio.mockResolvedValue([studioDraft]);
    getHmiVersionStudio.mockResolvedValue(studioDraft);
  });

  it("reloads the screen when save returns HMI_VERSION_NOT_FOUND", async () => {
    updateHmiDraft.mockRejectedValueOnce(
      new HmiApiError(404, {
        code: "HMI_VERSION_NOT_FOUND",
        message: "Version not found",
        fieldErrors: [],
      }),
    );
    const { result } = renderHook(() => useHmiStudioEditor("INDORE", "LINE-01"));
    await act(async () => {
      await result.current.pickScreen("scr-1", () => true);
    });
    await act(async () => {
      await result.current.saveDraft();
    });
    await waitFor(() => expect(listHmiVersionsStudio).toHaveBeenCalledTimes(2));
    expect(result.current.banner).toMatch(/reloading/i);
  });

  it("keeps local SYMBOL widget after HMI_AST_INVALID on save", async () => {
    updateHmiDraft.mockRejectedValue(
      new HmiApiError(400, {
        code: "HMI_AST_INVALID",
        message: "Invalid symbol key",
        fieldErrors: [{ field: "elements[0].symbolKey", message: "unknown" }],
      }),
    );
    const { result } = renderHook(() => useHmiStudioEditor("INDORE", "LINE-01"));
    await act(async () => {
      await result.current.pickScreen("scr-1", () => true);
    });
    await waitFor(() => {
      const el = result.current.localDoc?.elements[0];
      expect(el?.type === "SYMBOL" ? el.symbolKey : null).toBe("GARBAGE_KEY");
    });
    await act(async () => {
      await result.current.saveDraft();
    });
    expect(updateHmiDraft).toHaveBeenCalledTimes(1);
    const saved = result.current.localDoc?.elements[0];
    expect(saved?.type === "SYMBOL" ? saved.symbolKey : null).toBe("GARBAGE_KEY");
    expect(result.current.banner).toMatch(/Invalid symbol/i);
  });

  it("stays DRAFT when publish returns HMI_TAG_NOT_WRITABLE", async () => {
    publishHmiVersion.mockRejectedValue(
      new HmiApiError(422, {
        code: "HMI_TAG_NOT_WRITABLE",
        message: "Tag not writable",
        fieldErrors: [{ field: "elements[0].click.tagCode", message: "read-only" }],
      }),
    );
    const { result } = renderHook(() => useHmiStudioEditor("INDORE", "LINE-01"));
    await act(async () => {
      await result.current.pickScreen("scr-1", () => true);
    });
    await waitFor(() => expect(result.current.localDoc?.status).toBe("DRAFT"));
    expect(result.current.canPublishDraft).toBe(true);
    await act(async () => {
      await result.current.publishDraft();
    });
    expect(publishHmiVersion).toHaveBeenCalledTimes(1);
    expect(result.current.localDoc?.status).toBe("DRAFT");
    expect(result.current.publishErrors.join(" ")).toMatch(/HMI_TAG_NOT_WRITABLE/);
  });
});