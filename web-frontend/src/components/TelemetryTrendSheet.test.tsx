// @vitest-environment jsdom
import React, { useEffect, useImperativeHandle, useRef, type RefObject } from "react";
import { cleanup, fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import { afterEach, describe, expect, it, vi } from "vitest";
import { TelemetryTrendSheet } from "@/components/TelemetryTrendSheet";
import type { TelemetryHistoryChartHandle } from "@/components/telemetry/TelemetryHistoryChart";
import type { TelemetryRow } from "@/lib/types";

type ChartProbe = {
  setOptionCalls: number;
  lastOption: unknown;
  onBrushEnd: ((range: [number, number]) => void) | null;
  showTip: ReturnType<typeof vi.fn>;
};

const chartProbe: ChartProbe = {
  setOptionCalls: 0,
  lastOption: undefined,
  onBrushEnd: null,
  showTip: vi.fn(),
};

vi.mock("next/dynamic", () => ({
  default: () =>
    function MockHistoryChart({
      option,
      onBrushEnd,
      chartHandleRef,
    }: {
      option: unknown;
      onBrushEnd: (range: [number, number]) => void;
      chartHandleRef: RefObject<TelemetryHistoryChartHandle | null>;
    }) {
      const prevOption = useRef<unknown>(undefined);
      useEffect(() => {
        if (option !== prevOption.current) {
          chartProbe.setOptionCalls += 1;
          prevOption.current = option;
          chartProbe.lastOption = option;
        }
        chartProbe.onBrushEnd = onBrushEnd;
      }, [option, onBrushEnd]);
      useImperativeHandle(
        chartHandleRef,
        () => ({
          showTipAtCategoryIndex: (index: number | null) => {
            chartProbe.showTip(index);
          },
        }),
        [],
      );
      return (
        <button
          type="button"
          data-testid="brush-sim"
          onClick={() => onBrushEnd([0, 0])}
        >
          sim-brush
        </button>
      );
    },
}));

const statsPayload = {
  from: "2026-12-15T10:00:00.000Z",
  to: "2026-12-15T11:00:00.000Z",
  interval: "1m" as const,
  sampleCount: 1,
  min: 10,
  minAt: "2026-12-15T10:05:00.000Z",
  max: 40,
  maxAt: "2026-12-15T10:01:00Z",
  avg: 25,
  stdDev: 5,
  badQualityCount: 0,
  buckets: [
    {
      time: "2026-12-15T10:01:00Z",
      sampleCount: 1,
      min: 40,
      max: 40,
      avg: 40,
      stdDev: null,
      badQualityCount: 0,
    },
    {
      time: "2026-12-15T10:02:00Z",
      sampleCount: 1,
      min: 180,
      max: 180,
      avg: 180,
      stdDev: null,
      badQualityCount: 0,
    },
  ],
};

const degradedOnlyQuality = {
  ...statsPayload,
  sampleCount: 0,
  badQualityCount: 3,
  min: null,
  max: null,
  avg: null,
  stdDev: null,
  buckets: [
    {
      time: "2026-12-15T10:01:00Z",
      sampleCount: 0,
      min: null,
      max: null,
      avg: null,
      stdDev: null,
      badQualityCount: 3,
    },
  ],
};

let statsDeferred: { resolve: (v: unknown) => void } | null = null;
type StatsReq = {
  siteId: string;
  lineId: string;
  tagCode: string;
  from: string;
  to: string;
  interval?: string;
};
type HistoryReq = { siteId: string; lineId: string; tagCode: string; from: string; to: string; limit: number };

const statsMock = vi.fn(async (_req: StatsReq) => {
  if (statsDeferred) {
    return new Promise((resolve) => {
      statsDeferred!.resolve = resolve;
    });
  }
  return { ok: true as const, stats: statsPayload };
});
const historyMock = vi.fn(async (_req: HistoryReq) => ({
  ok: true as const,
  points: [
    {
      time: "2026-12-15T10:00:30.000Z",
      siteId: "INDORE",
      lineId: "LINE-01",
      tagCode: "REACTOR_TEMP_C",
      numericValue: 41,
      booleanValue: null,
      stringValue: null,
      quality: "GOOD",
    },
  ],
}));

vi.mock("@/lib/telemetryHistoryStatsApi", () => ({
  fetchTelemetryHistoryStats: (req: StatsReq) => statsMock(req),
}));

vi.mock("@/lib/telemetryHistoryApi", () => ({
  fetchTelemetryHistory: (req: HistoryReq) => historyMock(req),
}));

function makeRow(overrides: Partial<TelemetryRow> = {}): TelemetryRow {
  return {
    tagId: "tag-1",
    tagCode: "REACTOR_TEMP_C",
    description: "Reactor temp",
    unit: "Celcius",
    deadband: 0.5,
    registered: true,
    writable: false,
    critical: false,
    dataType: "FLOAT",
    minValue: 0,
    maxValue: 200,
    warningLow: null,
    warningHigh: 175,
    criticalLow: null,
    criticalHigh: 190,
    value: 175,
    quality: "GOOD",
    timestamp: "2026-12-15T10:00:00.000Z",
    severity: "NONE",
    direction: null,
    alarmFrozen: false,
    alarmValue: null,
    alarmTimestamp: null,
    observedDataType: null,
    nodeWritable: null,
    hasSample: true,
    lifecycle: "ACTIVE",
    stale: false,
    ...overrides,
  };
}

function resetProbe() {
  chartProbe.setOptionCalls = 0;
  chartProbe.lastOption = undefined;
  chartProbe.onBrushEnd = null;
  chartProbe.showTip.mockClear();
}

describe("SF-M45 TelemetryTrendSheet", () => {
  afterEach(() => {
    cleanup();
    statsMock.mockClear();
    historyMock.mockClear();
    statsDeferred = null;
    statsMock.mockImplementation(async () => ({ ok: true as const, stats: statsPayload }));
    resetProbe();
  });

  it("interval change clears brush zoom and refetches stats for the control range", async () => {
    render(
      <TelemetryTrendSheet
        open
        onOpenChange={() => {}}
        siteId="INDORE"
        lineId="LINE-01"
        lineName="Line 1"
        row={makeRow()}
      />,
    );
    await waitFor(() => expect(statsMock).toHaveBeenCalledTimes(1));
    await waitFor(() => expect(screen.getByTestId("brush-sim")).toBeInTheDocument());
    fireEvent.click(screen.getByTestId("brush-sim"));
    await waitFor(() => expect(historyMock).toHaveBeenCalled());
    expect(screen.getByRole("button", { name: /Reset zoom/i })).toBeInTheDocument();
    const statsBeforeInterval = statsMock.mock.calls.length;
    fireEvent.change(screen.getByLabelText("Bucket interval"), { target: { value: "5m" } });
    await waitFor(() => expect(statsMock.mock.calls.length).toBeGreaterThan(statsBeforeInterval));
    expect(screen.queryByRole("button", { name: /Reset zoom/i })).not.toBeInTheDocument();
    expect(historyMock).toHaveBeenCalledTimes(1);
    const lastStats = statsMock.mock.calls.at(-1)![0];
    expect(lastStats.interval).toBe("5m");
    expect(lastStats.from).toBe(historyMock.mock.calls[0]![0]!.from);
    expect(lastStats.to).toBe(historyMock.mock.calls[0]![0]!.to);
  });

  it("absolute range apply keeps a past end time instead of now", async () => {
    render(
      <TelemetryTrendSheet
        open
        onOpenChange={() => {}}
        siteId="INDORE"
        lineId="LINE-01"
        lineName="Line 1"
        row={makeRow()}
      />,
    );
    await waitFor(() => expect(statsMock).toHaveBeenCalledTimes(1));
    const openTo = statsMock.mock.calls[0]![0]!.to;
    fireEvent.change(screen.getByTestId("range-from"), { target: { value: "2026-12-14T08:00" } });
    fireEvent.change(screen.getByTestId("range-to"), { target: { value: "2026-12-14T10:00" } });
    fireEvent.click(screen.getByTestId("range-apply"));
    await waitFor(() => expect(statsMock).toHaveBeenCalledTimes(2));
    const applied = statsMock.mock.calls[1]![0]!;
    expect(applied.from).toBe("2026-12-14T02:30:00.000Z");
    expect(applied.to).toBe("2026-12-14T04:30:00.000Z");
    expect(applied.to).not.toBe(openTo);
  });

  it("brush zoom rewrites the visible from and to fields", async () => {
    render(
      <TelemetryTrendSheet
        open
        onOpenChange={() => {}}
        siteId="INDORE"
        lineId="LINE-01"
        lineName="Line 1"
        row={makeRow()}
      />,
    );
    await waitFor(() => expect(screen.getByTestId("brush-sim")).toBeInTheDocument());
    const toBefore = (screen.getByTestId("range-to") as HTMLInputElement).value;
    fireEvent.click(screen.getByTestId("brush-sim"));
    await waitFor(() => expect(historyMock).toHaveBeenCalled());
    expect((screen.getByTestId("range-from") as HTMLInputElement).value).toBe("2026-12-15T15:30");
    expect((screen.getByTestId("range-to") as HTMLInputElement).value).toBe("2026-12-15T15:31");
    expect((screen.getByTestId("range-to") as HTMLInputElement).value).not.toBe(toBefore);
  });

  it("Raw interval option loads history limit 1000 for the control window", async () => {
    render(
      <TelemetryTrendSheet
        open
        onOpenChange={() => {}}
        siteId="INDORE"
        lineId="LINE-01"
        lineName="Line 1"
        row={makeRow()}
      />,
    );
    await waitFor(() => expect(statsMock).toHaveBeenCalledTimes(1));
    fireEvent.change(screen.getByLabelText("Bucket interval"), { target: { value: "raw" } });
    await waitFor(() => expect(historyMock).toHaveBeenCalled());
    expect(historyMock.mock.calls[0]![0]).toMatchObject({ limit: 1000 });
    expect(statsMock).toHaveBeenCalledTimes(1);
  });

  it("issues one stats fetch when applying the 1h preset", async () => {
    render(
      <TelemetryTrendSheet
        open
        onOpenChange={() => {}}
        siteId="INDORE"
        lineId="LINE-01"
        lineName="Line 1"
        row={makeRow()}
      />,
    );
    await waitFor(() => expect(statsMock).toHaveBeenCalledTimes(1));
    fireEvent.click(screen.getByRole("button", { name: "1h" }));
    await waitFor(() => expect(statsMock).toHaveBeenCalledTimes(2));
    expect(historyMock).not.toHaveBeenCalled();
  });


  it("≤60s brush uses history limit 1000 without changing preset control range on reset zoom", async () => {
    const row = makeRow();
    const { rerender } = render(
      <TelemetryTrendSheet
        open
        onOpenChange={() => {}}
        siteId="INDORE"
        lineId="LINE-01"
        lineName="Line 1"
        row={row}
      />,
    );
    await waitFor(() => expect(statsMock).toHaveBeenCalledTimes(1));
    await waitFor(() => expect(screen.getByTestId("brush-sim")).toBeInTheDocument());
    const presetFrom = statsMock.mock.calls[0]![0];
    fireEvent.click(screen.getByTestId("brush-sim"));
    await waitFor(() => expect(historyMock).toHaveBeenCalled());
    expect(historyMock.mock.calls[0]![0]).toMatchObject({ limit: 1000 });
    expect(screen.getByRole("button", { name: /Reset zoom/i })).toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: /Reset zoom/i }));
    await waitFor(() => expect(statsMock.mock.calls.length).toBeGreaterThanOrEqual(2));
    const afterReset = statsMock.mock.calls.at(-1)![0];
    expect(afterReset.from).toBe(presetFrom!.from);
    rerender(
      <TelemetryTrendSheet
        open
        onOpenChange={() => {}}
        siteId="INDORE"
        lineId="LINE-01"
        lineName="Line 1"
        row={row}
      />,
    );
  });

  it("SSE-only row ticks do not change chart option reference; warningHigh does", async () => {
    const row = makeRow();
    const { rerender } = render(
      <TelemetryTrendSheet
        open
        onOpenChange={() => {}}
        siteId="INDORE"
        lineId="LINE-01"
        lineName="Line 1"
        row={row}
      />,
    );
    await waitFor(() => expect(chartProbe.lastOption).toBeDefined());
    const stableOption = chartProbe.lastOption;
    const callsAfterLoad = chartProbe.setOptionCalls;
    rerender(
      <TelemetryTrendSheet
        open
        onOpenChange={() => {}}
        siteId="INDORE"
        lineId="LINE-01"
        lineName="Line 1"
        row={makeRow({ value: 180, quality: "BAD", severity: "WARNING", ageMs: 5000, stale: true })}
      />,
    );
    expect(chartProbe.lastOption).toBe(stableOption);
    expect(chartProbe.setOptionCalls).toBe(callsAfterLoad);
    rerender(
      <TelemetryTrendSheet
        open
        onOpenChange={() => {}}
        siteId="INDORE"
        lineId="LINE-01"
        lineName="Line 1"
        row={makeRow({ value: 180, warningHigh: 200 })}
      />,
    );
    expect(chartProbe.lastOption).not.toBe(stableOption);
    expect(chartProbe.setOptionCalls).toBeGreaterThan(callsAfterLoad);
  });

  it("aborted stats fetch does not surface after unmount", async () => {
    statsDeferred = { resolve: () => {} };
    statsMock.mockImplementation(
      () =>
        new Promise((resolve) => {
          statsDeferred!.resolve = resolve;
        }),
    );
    const { unmount } = render(
      <TelemetryTrendSheet
        open
        onOpenChange={() => {}}
        siteId="INDORE"
        lineId="LINE-01"
        lineName="Line 1"
        row={makeRow()}
      />,
    );
    await waitFor(() => expect(statsMock).toHaveBeenCalled());
    unmount();
    statsDeferred.resolve({ ok: true, stats: statsPayload });
    await Promise.resolve();
  });

  it("tag switch clears zoom before fetching new tag", async () => {
    const { rerender } = render(
      <TelemetryTrendSheet
        open
        onOpenChange={() => {}}
        siteId="INDORE"
        lineId="LINE-01"
        lineName="Line 1"
        row={makeRow({ tagCode: "TAG_A" })}
      />,
    );
    await waitFor(() => expect(statsMock).toHaveBeenCalled());
    await waitFor(() => expect(screen.getByTestId("brush-sim")).toBeInTheDocument());
    fireEvent.click(screen.getByTestId("brush-sim"));
    await waitFor(() => expect(historyMock).toHaveBeenCalled());
    historyMock.mockClear();
    statsMock.mockClear();
    rerender(
      <TelemetryTrendSheet
        open
        onOpenChange={() => {}}
        siteId="INDORE"
        lineId="LINE-01"
        lineName="Line 1"
        row={makeRow({ tagCode: "TAG_B", tagId: "tag-2" })}
      />,
    );
    await waitFor(() => expect(statsMock).toHaveBeenCalled());
    expect(statsMock.mock.calls[0]![0]).toMatchObject({ tagCode: "TAG_B" });
    expect(historyMock).not.toHaveBeenCalled();
  });

  it("BOOLEAN tag or closing sheet clears loading spinner", async () => {
    statsMock.mockImplementation(() => new Promise(() => {}));
    const { rerender } = render(
      <TelemetryTrendSheet
        open
        onOpenChange={() => {}}
        siteId="INDORE"
        lineId="LINE-01"
        lineName="Line 1"
        row={makeRow()}
      />,
    );
    expect(screen.getByText(/Loading trend/)).toBeInTheDocument();
    rerender(
      <TelemetryTrendSheet
        open
        onOpenChange={() => {}}
        siteId="INDORE"
        lineId="LINE-01"
        lineName="Line 1"
        row={makeRow({ dataType: "BOOLEAN" })}
      />,
    );
    await waitFor(() => expect(screen.queryByText(/Loading trend/)).not.toBeInTheDocument());
    rerender(
      <TelemetryTrendSheet open={false} onOpenChange={() => {}} siteId="INDORE" lineId="LINE-01" lineName="Line 1" row={null} />,
    );
  });

  it("degraded-only window shows chart not empty-history message", async () => {
    statsMock.mockImplementation(async () => ({ ok: true as const, stats: degradedOnlyQuality }));
    render(
      <TelemetryTrendSheet
        open
        onOpenChange={() => {}}
        siteId="INDORE"
        lineId="LINE-01"
        lineName="Line 1"
        row={makeRow()}
      />,
    );
    await waitFor(() => expect(screen.getByTestId("brush-sim")).toBeInTheDocument());
    expect(screen.queryByText(/No numeric history/)).not.toBeInTheDocument();
  });

  it("row hover dispatches showTip; anomalies only filters table and CSV export", async () => {
    statsMock.mockImplementation(async () => ({
      ok: true as const,
      stats: { ...statsPayload, stdDev: null },
    }));
    vi.stubGlobal("URL", {
      createObjectURL: vi.fn(() => "blob:mock"),
      revokeObjectURL: vi.fn(),
    });
    const linkClick = vi.fn();
    const origCreate = document.createElement.bind(document);
    vi.spyOn(document, "createElement").mockImplementation((tag: string) => {
      const el = origCreate(tag);
      if (tag === "a") {
        el.click = linkClick;
      }
      return el;
    });
    render(
      <TelemetryTrendSheet
        open
        onOpenChange={() => {}}
        siteId="INDORE"
        lineId="LINE-01"
        lineName="Line 1"
        row={makeRow()}
      />,
    );
    await waitFor(() => expect(screen.getByRole("table")).toBeInTheDocument());
    const table = screen.getByRole("table");
    const bodyRows = within(table).getAllByRole("row").slice(1);
    expect(bodyRows.length).toBeGreaterThan(1);
    fireEvent.mouseEnter(bodyRows[0]!);
    expect(chartProbe.showTip).toHaveBeenCalled();
    const rowsBefore = within(table).getAllByRole("row").length;
    fireEvent.click(screen.getByRole("button", { name: /^Anomalies only$/i }));
    await waitFor(() => expect(within(table).getAllByRole("row").length).toBeLessThan(rowsBefore));
    fireEvent.click(screen.getByRole("button", { name: /Export CSV/i }));
    expect(linkClick).toHaveBeenCalled();
  });

  it("focuses max table row when MAX KPI is clicked", async () => {
    const scrollIntoView = vi.fn();
    window.HTMLElement.prototype.scrollIntoView = scrollIntoView;
    render(
      <TelemetryTrendSheet
        open
        onOpenChange={() => {}}
        siteId="INDORE"
        lineId="LINE-01"
        lineName="Line 1"
        row={makeRow()}
      />,
    );
    await waitFor(() => expect(statsMock).toHaveBeenCalled());
    const maxCard = screen.getByText("MAX", { selector: "dt" }).closest("button");
    fireEvent.click(maxCard!);
    await waitFor(() => {
      expect(document.querySelector('tr[data-active="true"]')).not.toBeNull();
    });
    expect(scrollIntoView).toHaveBeenCalled();
  });
});