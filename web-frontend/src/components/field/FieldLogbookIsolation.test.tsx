// @vitest-environment jsdom
import { cleanup, render, screen, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { FieldLogbookLayout } from "@/components/field/FieldLogbookLayout";
import { RoundEquipmentTabs } from "@/components/field/RoundEquipmentTabs";
import { grantQrScan } from "@/lib/roundQrGrant";
import type { EquipmentByQrResponse, ReadingHistoryPageResponse } from "@/lib/logbookTypes";

vi.mock("@/components/AuthProvider", () => ({
  useAuth: () => ({
    state: {
      status: "authenticated",
      user: { displayName: "Op One", role: "OPERATOR", actorId: "op@x" },
    },
    signOut: vi.fn(),
    refresh: vi.fn(),
  }),
}));

const equipment: EquipmentByQrResponse = {
  id: "eq-1",
  siteId: "INDORE",
  lineId: "LINE-01",
  siteName: "Indore",
  lineName: "Line 01",
  areaName: "Boiler",
  businessId: "EQ-1",
  qrToken: "tok-abc",
  qrUrl: "https://sf.local/round/scan/tok-abc",
  active: true,
  parameters: [
    {
      id: "p1",
      equipmentId: "eq-1",
      name: "Steam pressure",
      unit: "bar",
      minValue: 0,
      maxValue: 20,
      active: true,
      linkedTagId: null,
      linkedTagCode: null,
      discrepancyDelta: null,
      liveTelemetry: null,
    },
  ],
};

const historyPage: ReadingHistoryPageResponse = {
  items: [
    {
      id: "r1",
      siteId: "INDORE",
      lineId: "LINE-01",
      equipmentId: "eq-1",
      equipmentBusinessId: "EQ-1",
      parameterId: "p1",
      parameterName: "Steam pressure",
      unit: "bar",
      unregistered: false,
      minValue: 0,
      maxValue: 20,
      valueText: "12",
      valueNumeric: 12,
      recordedBy: "op@x",
      recordedAt: "2026-01-01T12:00:00Z",
      clientCapturedAt: null,
      hasEvidence: false,
      evidenceUrl: null,
      evidenceReview: null,
      updatedBy: null,
      correctionRequestStatus: "PENDING",
    },
    {
      id: "r2",
      siteId: "INDORE",
      lineId: "LINE-01",
      equipmentId: "eq-1",
      equipmentBusinessId: "EQ-1",
      parameterId: "p1",
      parameterName: "Steam pressure",
      unit: "bar",
      unregistered: false,
      minValue: 0,
      maxValue: 20,
      valueText: "11",
      valueNumeric: 11,
      recordedBy: "op@x",
      recordedAt: "2026-01-01T11:00:00Z",
      clientCapturedAt: null,
      hasEvidence: false,
      evidenceUrl: null,
      evidenceReview: null,
      updatedBy: null,
      correctionRequestStatus: null,
    },
  ],
  page: 0,
  size: 50,
  totalElements: 2,
  totalPages: 1,
};

function mockFetch() {
  vi.stubGlobal(
    "fetch",
    vi.fn(async (input: RequestInfo | URL) => {
      const url = typeof input === "string" ? input : input.toString();
      if (url.includes("/equipment/by-qr/")) {
        return new Response(JSON.stringify(equipment), { status: 200 });
      }
      if (url.includes("/readings/history")) {
        return new Response(JSON.stringify(historyPage), { status: 200 });
      }
      if (url.includes("/readings/series")) {
        return new Response(
          JSON.stringify({
            points: [],
            interval: "1h",
            summary: { sampleCount: 2, max: 10, avg: 9, stdDev: 1 },
            buckets: [
              {
                time: "2026-01-01T09:00:00.000Z",
                sampleCount: 1,
                max: 8,
                avg: 8,
                stdDev: null,
              },
              {
                time: "2026-01-01T10:00:00.000Z",
                sampleCount: 1,
                max: 10,
                avg: 10,
                stdDev: null,
              },
            ],
          }),
          { status: 200 },
        );
      }
      return new Response("not found", { status: 404 });
    }),
  );
}

describe("SF-M54-02 Field logbook isolation", () => {
  beforeEach(() => {
    sessionStorage.clear();
    mockFetch();
  });

  afterEach(() => {
    cleanup();
    vi.unstubAllGlobals();
  });

  it("field shell has no console SCADA chrome", () => {
    render(
      <FieldLogbookLayout>
        <RoundEquipmentTabs qrToken="tok-abc" />
      </FieldLogbookLayout>,
    );
    expect(screen.queryByText("Live Console")).not.toBeInTheDocument();
    expect(screen.queryByRole("link", { name: /batches/i })).not.toBeInTheDocument();
    expect(screen.queryByRole("link", { name: /recipes/i })).not.toBeInTheDocument();
    expect(screen.queryByRole("link", { name: /registry/i })).not.toBeInTheDocument();
    expect(screen.queryByRole("link", { name: /audit/i })).not.toBeInTheDocument();
    expect(screen.getByText("Round logbook")).toBeInTheDocument();
  });

  it("locks Enter without QR grant; unlocks after grantQrScan", async () => {
    const user = userEvent.setup();
    render(<RoundEquipmentTabs qrToken="tok-abc" />);
    const nav = screen.getByRole("navigation");
    const tabs = within(nav).getAllByRole("button");
    expect(tabs).toHaveLength(3);
    expect(tabs.map((b) => b.textContent)).toEqual(["Enter", "History", "Trends"]);
    expect(tabs[0]).toBeDisabled();
    expect(screen.getByText(/Scan the equipment QR code/i)).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: /^Submit readings$/ })).not.toBeInTheDocument();

    grantQrScan("tok-abc");
    cleanup();
    render(<RoundEquipmentTabs qrToken="tok-abc" />);
    const enter = screen.getByRole("button", { name: "Enter" });
    expect(enter).not.toBeDisabled();
    await user.click(enter);
    expect(await screen.findByRole("button", { name: /^Submit readings$/ })).toBeInTheDocument();
  });

  it("SF-M59-04 shows Unregistered badge on ad-hoc history rows", async () => {
    const withAdhoc: ReadingHistoryPageResponse = {
      ...historyPage,
      items: [
        {
          ...historyPage.items[0],
          id: "r-adhoc",
          parameterId: null,
          parameterName: "=cmd",
          unregistered: true,
          valueText: "@x",
        },
      ],
    };
    vi.stubGlobal(
      "fetch",
      vi.fn(async (input: RequestInfo | URL) => {
        const url = typeof input === "string" ? input : input.toString();
        if (url.includes("/equipment/by-qr/")) {
          return new Response(JSON.stringify(equipment), { status: 200 });
        }
        if (url.includes("/readings/history")) {
          return new Response(JSON.stringify(withAdhoc), { status: 200 });
        }
        return new Response("not found", { status: 404 });
      }),
    );
    render(<RoundEquipmentTabs qrToken="tok-abc" />);
    expect(await screen.findByText("Unregistered")).toBeInTheDocument();
    expect(screen.queryByText(/discrepancy/i)).not.toBeInTheDocument();
  });

  it("history is read-only with correction badges", async () => {
    render(<RoundEquipmentTabs qrToken="tok-abc" />);
    expect(await screen.findByText("PENDING")).toBeInTheDocument();
    expect(screen.getByRole("button", { name: /Request pending/i })).toBeDisabled();
    expect(screen.getByRole("button", { name: "Request correction" })).toBeEnabled();
    expect(screen.queryByRole("button", { name: /delete/i })).not.toBeInTheDocument();
    expect(screen.queryByRole("button", { name: /edit/i })).not.toBeInTheDocument();
  });
});