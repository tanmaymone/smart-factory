// @vitest-environment jsdom
import { cleanup, render, screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { LogbookMonitorConsole } from "@/components/logbook/LogbookMonitorConsole";
import type { LogbookMonitorOverviewResponse } from "@/lib/logbookTypes";

const fetchMock = vi.fn();
let mockRole = "SUPERVISOR";

const overviewFixture: LogbookMonitorOverviewResponse = {
  siteId: "INDORE",
  lineId: "LINE-01",
  from: "2026-01-01T00:00:00.000Z",
  to: "2026-01-02T00:00:00.000Z",
  summary: {
    readingsCount: 2,
    operatorsCount: 1,
    totalParameters: 3,
    okCount: 1,
    outOfRangeCount: 1,
    noReadingCount: 1,
    discrepancyCount: 0,
  },
  equipment: [
    {
      equipmentId: "e1",
      siteId: "INDORE",
      lineId: "LINE-01",
      areaName: "Area-A",
      businessId: "PUMP-1",
      qrToken: "qr-1",
      parameters: [
        {
          parameterId: "p-ok",
          parameterName: "Pressure",
          unit: "bar",
          unregistered: false,
          minValue: 0,
          maxValue: 10,
          status: "ok",
          latestReadingId: "r1",
          latestValueText: "5",
          latestValueNumeric: 5,
          recordedBy: "op1",
          recordedAt: "2026-01-01T12:00:00.000Z",
          hasEvidence: false,
          evidenceUrl: null,
          evidenceReview: null,
          linkedTagId: null,
          linkedTagCode: null,
          discrepancyDelta: null,
          liveTelemetry: null,
        },
        {
          parameterId: "p-bad",
          parameterName: "Temp",
          unit: "C",
          unregistered: false,
          minValue: 0,
          maxValue: 50,
          status: "out_of_range",
          latestReadingId: "r2",
          latestValueText: "90",
          latestValueNumeric: 90,
          recordedBy: "op1",
          recordedAt: "2026-01-01T12:05:00.000Z",
          hasEvidence: false,
          evidenceUrl: null,
          evidenceReview: null,
          linkedTagId: null,
          linkedTagCode: null,
          discrepancyDelta: null,
          liveTelemetry: null,
        },
        {
          parameterId: "p-quiet",
          parameterName: "Flow",
          unit: null,
          unregistered: false,
          minValue: null,
          maxValue: null,
          status: "no_reading",
          latestReadingId: null,
          latestValueText: null,
          latestValueNumeric: null,
          recordedBy: null,
          recordedAt: null,
          hasEvidence: false,
          evidenceUrl: null,
          evidenceReview: null,
          linkedTagId: null,
          linkedTagCode: null,
          discrepancyDelta: null,
          liveTelemetry: null,
        },
      ],
    },
    {
      equipmentId: "e2",
      siteId: "INDORE",
      lineId: "LINE-01",
      areaName: "Area-B",
      businessId: "PUMP-2",
      qrToken: "qr-2",
      parameters: [
        {
          parameterId: "p-all-ok",
          parameterName: "Level",
          unit: "%",
          unregistered: false,
          minValue: 0,
          maxValue: 100,
          status: "ok",
          latestReadingId: "r3",
          latestValueText: "40",
          latestValueNumeric: 40,
          recordedBy: "op2",
          recordedAt: "2026-01-01T11:00:00.000Z",
          hasEvidence: false,
          evidenceUrl: null,
          evidenceReview: null,
          linkedTagId: null,
          linkedTagCode: null,
          discrepancyDelta: null,
          liveTelemetry: null,
        },
      ],
    },
  ],
  recentReadings: [],
};

vi.mock("@/components/AuthProvider", () => ({
  useAuth: () => ({
    state: {
      status: "authenticated",
      user: { role: mockRole, displayName: "U", actorId: "u" },
    },
    refresh: vi.fn(),
    signOut: vi.fn(),
  }),
}));

vi.mock("next/navigation", () => ({
  useSearchParams: () => new URLSearchParams("siteId=INDORE&lineId=LINE-01"),
  useRouter: () => ({ replace: vi.fn() }),
  usePathname: () => "/logbook/monitor",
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

describe("SF-M55 monitor console", () => {
  beforeEach(() => {
    mockRole = "SUPERVISOR";
    vi.stubGlobal("fetch", fetchMock);
    fetchMock.mockReset();
    fetchMock.mockImplementation(async (url: string) => {
      if (url.includes("/api/logbook/monitor/overview")) {
        return { ok: true, json: async () => overviewFixture };
      }
      if (url.includes("/api/logbook/readings/series")) {
        return {
          ok: true,
          json: async () => ({
            points: [],
            interval: "1h",
            summary: { sampleCount: 2, max: 5, avg: 4.5, stdDev: 0.5 },
            buckets: [
              {
                time: "2026-01-01T10:00:00.000Z",
                sampleCount: 1,
                max: 4,
                avg: 4,
                stdDev: null,
              },
              {
                time: "2026-01-01T11:00:00.000Z",
                sampleCount: 1,
                max: 5,
                avg: 5,
                stdDev: null,
              },
            ],
          }),
        };
      }
      throw new Error(`Unexpected fetch ${url}`);
    });
  });

  afterEach(() => {
    cleanup();
    vi.unstubAllGlobals();
  });

  it("renders summary and status badges for SUPERVISOR", async () => {
    render(<LogbookMonitorConsole />);
    await waitFor(() => expect(screen.getByText("PUMP-1")).toBeInTheDocument());
    expect(screen.getByText("Readings")).toBeInTheDocument();
    expect(screen.getByText("2")).toBeInTheDocument();
    expect(screen.getAllByText(/out of range/i).length).toBeGreaterThan(0);
    expect(screen.getAllByText(/no reading/i).length).toBeGreaterThan(0);
  });

  it("filters attention equipment", async () => {
    const user = userEvent.setup();
    render(<LogbookMonitorConsole />);
    await waitFor(() => expect(screen.getByText("PUMP-1")).toBeInTheDocument());
    expect(screen.getByText("PUMP-2")).toBeInTheDocument();
    await user.click(screen.getByRole("button", { name: "Attention" }));
    expect(screen.getByText("PUMP-1")).toBeInTheDocument();
    expect(screen.queryByText("PUMP-2")).not.toBeInTheDocument();
  });

  it("opens trend sheet against readings series", async () => {
    const user = userEvent.setup();
    render(<LogbookMonitorConsole />);
    await waitFor(() => expect(screen.getByText("PUMP-1")).toBeInTheDocument());
    const trendButtons = screen.getAllByRole("button", { name: "Trend" });
    await user.click(trendButtons[0]!);
    await waitFor(() =>
      expect(fetchMock).toHaveBeenCalledWith(
        expect.stringMatching(/\/api\/logbook\/readings\/series.*interval=/),
        expect.anything(),
      ),
    );
    expect(screen.queryByText(/GET \/api\//)).not.toBeInTheDocument();
  });

  it("shows non-mutating correction modal for OPERATOR only", async () => {
    const user = userEvent.setup();
    render(<LogbookMonitorConsole />);
    await waitFor(() =>
      expect(screen.getAllByRole("button", { name: /^Request correction$/ }).length).toBeGreaterThan(0),
    );
    await user.click(screen.getAllByRole("button", { name: /^Request correction$/ })[0]!);
    expect(screen.getByRole("button", { name: /^Submit request$/ })).toBeDisabled();
    const mutationCalls = fetchMock.mock.calls.filter(
      ([url]) => typeof url === "string" && !url.includes("overview") && !url.includes("series"),
    );
    expect(mutationCalls).toHaveLength(0);
  });

  it("hides correction actions for VIEWER", async () => {
    mockRole = "VIEWER";
    render(<LogbookMonitorConsole />);
    await waitFor(() => expect(screen.getByText("PUMP-1")).toBeInTheDocument());
    expect(screen.queryByRole("button", { name: /^Request correction$/ })).not.toBeInTheDocument();
  });
});