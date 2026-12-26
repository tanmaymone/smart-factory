// @vitest-environment jsdom
import { cleanup, render, screen, waitFor } from "@testing-library/react";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { HmiRuntime } from "@/components/hmi/HmiRuntime";

vi.mock("@/lib/streamSession", () => ({
  connectTelemetryStream: vi.fn(() => ({ abort: vi.fn() })),
}));

const { subscribeTelemetryStream } = vi.hoisted(() => ({
  subscribeTelemetryStream: vi.fn(),
}));

vi.mock("@/lib/telemetryStreamHub", () => ({
  subscribeTelemetryStream,
  setTelemetryStreamScope: vi.fn(),
}));

vi.mock("@/components/TelemetryStreamProvider", () => ({
  useConsoleStreamStatus: () => "live",
}));

vi.mock("@/components/AuthProvider", () => ({
  useAuth: () => ({
    state: {
      status: "authenticated",
      user: { role: "OPERATOR", actorId: "op@x", displayName: "Operator" },
    },
    refresh: vi.fn(),
  }),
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

const fetchMock = vi.fn();

const { runtimeFixture } = vi.hoisted(() => {
  const runtimeFixture = {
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
        type: "IO_FIELD",
        id: "io1",
        x: 10,
        y: 10,
        width: 100,
        height: 30,
        z: 1,
        click: { type: "NONE" },
        rules: [],
        tagCode: "PT-101",
        fractionDigits: 1,
        showUnit: true,
      },
    ],
    referencedTagCodes: ["PT-101"],
    configHash: null,
    ownerActorId: "a",
    createdBy: "a",
    publishedBy: "a",
    createdAt: "2026-01-01T00:00:00Z",
    publishedAt: "2026-01-01T00:00:00Z",
  },
  tags: [
    {
      tagCode: "PT-101",
      description: null,
      unit: "bar",
      dataType: "FLOAT",
      writable: false,
      minValue: null,
      maxValue: null,
      lifecycle: "ACTIVE",
    },
  ],
};
  return { runtimeFixture };
});

vi.mock("@/lib/hmiApi", async (importOriginal) => {
  const mod = await importOriginal<typeof import("@/lib/hmiApi")>();
  return {
    ...mod,
    fetchHmiRuntime: vi.fn(() => Promise.resolve(runtimeFixture)),
    listHmiScreens: vi.fn(() =>
      Promise.resolve([
        {
          id: runtimeFixture.screen.id,
          siteId: runtimeFixture.screen.siteId,
          lineId: runtimeFixture.screen.lineId,
          screenCode: runtimeFixture.screen.screenCode,
          name: runtimeFixture.screen.name,
          isDefault: runtimeFixture.screen.isDefault,
          ownerActorId: runtimeFixture.screen.ownerActorId,
          createdAt: runtimeFixture.screen.createdAt,
          updatedAt: runtimeFixture.screen.updatedAt,
          publishedVersionNumber: 1,
        },
      ]),
    ),
  };
});

describe("SF-M72-01", () => {
  let tagHandler: ((data: string) => void) | undefined;

  beforeEach(() => {
    subscribeTelemetryStream.mockImplementation((handlers) => {
      tagHandler = handlers.onTag;
      handlers.onStatus?.("live");
      return () => undefined;
    });
    vi.stubGlobal("fetch", fetchMock);
    fetchMock.mockImplementation((url: string) => {
      if (url.includes("/api/telemetry/latest")) {
        return Promise.resolve({
          ok: true,
          json: async () => [
            {
              siteId: "INDORE",
              lineId: "LINE-01",
              tagCode: "PT-101",
              value: 1.2,
              quality: "GOOD",
              stale: false,
              hasSample: true,
            },
          ],
        });
      }
      if (url.includes("/api/telemetry/alarms")) {
        return Promise.resolve({ ok: true, json: async () => [] });
      }
      if (url.includes("/api/registry/tags")) {
        return Promise.resolve({
          ok: true,
          json: async () => [
            {
              id: "t1",
              siteId: "INDORE",
              lineId: "LINE-01",
              tagCode: "PT-101",
              description: "P",
              protocol: "OPC_UA",
              endpointUrl: "x",
              externalAddress: "x",
              dataType: "FLOAT",
              unit: "bar",
              writable: false,
              minValue: null,
              maxValue: null,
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
      if (url.includes("/api/telemetry/edge-status")) {
        return Promise.resolve({ ok: true, json: async () => [] });
      }
      return Promise.resolve({ ok: true, json: async () => [] });
    });
  });

  afterEach(() => {
    cleanup();
    fetchMock.mockReset();
    subscribeTelemetryStream.mockReset();
    vi.unstubAllGlobals();
  });

  it("updates widget from TAG_UPDATE on shared hub", async () => {
    const { connectTelemetryStream } = await import("@/lib/streamSession");
    render(<HmiRuntime />);
    await waitFor(() => expect(screen.getByTestId("hmi-runtime-canvas")).toBeInTheDocument());
    await waitFor(() => expect(screen.getByText(/1\.2 bar/)).toBeInTheDocument());
    tagHandler?.(
      JSON.stringify({
        siteId: "INDORE",
        lineId: "LINE-01",
        tagCode: "PT-101",
        value: 2.5,
        quality: "GOOD",
        stale: false,
      }),
    );
    await waitFor(() => expect(screen.getByText(/2\.5 bar/)).toBeInTheDocument());
    expect(connectTelemetryStream).not.toHaveBeenCalled();
  });
});