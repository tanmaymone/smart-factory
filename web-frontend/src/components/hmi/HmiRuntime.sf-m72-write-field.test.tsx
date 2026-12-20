// @vitest-environment jsdom
import { cleanup, render, screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { HmiRuntime } from "@/components/hmi/HmiRuntime";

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
          type: "WRITE_FIELD",
          id: "wf1",
          x: 10,
          y: 10,
          width: 120,
          height: 32,
          z: 1,
          click: { type: "NONE" },
          rules: [],
          tagCode: "SP-1",
          fractionDigits: 1,
          showUnit: false,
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
  };
});

function stubFetch() {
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
            tagId: "tid",
            tagCode: "SP-1",
            value: 10,
            quality: "GOOD",
            stale: false,
            hasSample: true,
            writable: true,
            dataType: "FLOAT",
            minValue: 0,
            maxValue: 100,
            lifecycle: "ACTIVE",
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
}

describe("SF-M72 WRITE_FIELD", () => {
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
    stubFetch();
  });

  afterEach(() => {
    cleanup();
    vi.unstubAllGlobals();
  });

  it("does not POST until toast Save with reason", async () => {
    const user = userEvent.setup();
    submitCommand.mockResolvedValueOnce({
      ok: true,
      response: { commandId: "c1", status: "VALIDATED_DISPATCHED" },
    });
    render(<HmiRuntime />);
    await waitFor(() => expect(screen.getByTestId("hmi-write-field-input")).toBeInTheDocument());
    expect(screen.getByTestId("hmi-writable-field-mark")).toBeInTheDocument();
    const input = screen.getByTestId("hmi-write-field-input");
    await user.clear(input);
    await user.type(input, "42");
    await user.tab();
    await waitFor(() => expect(screen.getByTestId("hmi-write-field-toast")).toBeInTheDocument());
    expect(submitCommand).not.toHaveBeenCalled();
    await user.type(screen.getByRole("textbox", { name: "Logbook reason" }), "Adjust setpoint");
    await user.click(screen.getByRole("button", { name: "Save" }));
    await waitFor(() => expect(submitCommand).toHaveBeenCalledTimes(1));
    expect(submitCommand.mock.calls[0]?.[0]).toMatchObject({
      siteId: "INDORE",
      lineId: "LINE-01",
      tagCode: "SP-1",
      targetValue: 42,
    });
  });

  it("Cancel on toast restores without POST", async () => {
    const user = userEvent.setup();
    render(<HmiRuntime />);
    await waitFor(() => expect(screen.getByTestId("hmi-write-field-input")).toBeInTheDocument());
    const input = screen.getByTestId("hmi-write-field-input");
    await user.clear(input);
    await user.type(input, "55");
    await user.tab();
    await waitFor(() => expect(screen.getByTestId("hmi-write-field-toast")).toBeInTheDocument());
    await user.click(screen.getByRole("button", { name: "Cancel" }));
    await waitFor(() => expect(screen.queryByTestId("hmi-write-field-toast")).not.toBeInTheDocument());
    expect(submitCommand).not.toHaveBeenCalled();
    expect((input as HTMLInputElement).value).toBe("10");
  });

  it("VIEWER sees readout not input", async () => {
    useAuthMock.mockReturnValue({
      state: {
        status: "authenticated",
        user: { role: "VIEWER", actorId: "v@x", displayName: "Viewer" },
      },
      refresh: vi.fn(),
    });
    render(<HmiRuntime />);
    await waitFor(() => expect(screen.getByText("10.0")).toBeInTheDocument());
    expect(screen.queryByTestId("hmi-write-field-input")).not.toBeInTheDocument();
    expect(screen.queryByTestId("hmi-writable-field-mark")).not.toBeInTheDocument();
  });
});