// @vitest-environment jsdom
import { cleanup, render, screen, within } from "@testing-library/react";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { FieldLogbookLayout } from "@/components/field/FieldLogbookLayout";
import { RoundEquipmentTabs } from "@/components/field/RoundEquipmentTabs";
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
  items: [],
  page: 0,
  size: 50,
  totalElements: 0,
  totalPages: 0,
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

describe("SF-M58-01 field round sign-off smoke", () => {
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
    expect(screen.queryByRole("link", { name: /registry/i })).not.toBeInTheDocument();
    expect(screen.queryByRole("link", { name: /audit/i })).not.toBeInTheDocument();
    expect(screen.getByText("Round logbook")).toBeInTheDocument();
  });

  it("exposes Enter, History, and Trends tabs only", () => {
    render(<RoundEquipmentTabs qrToken="tok-abc" />);
    const nav = screen.getByRole("navigation");
    const tabs = within(nav).getAllByRole("button");
    expect(tabs.map((t) => t.textContent?.trim())).toEqual(["Enter", "History", "Trends"]);
  });
});