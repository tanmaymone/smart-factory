// @vitest-environment jsdom
import { act, cleanup, render } from "@testing-library/react";
import { useRef } from "react";
import { afterEach, beforeAll, describe, expect, it, vi } from "vitest";
import type { TelemetryHistoryChartHandle } from "@/components/telemetry/TelemetryHistoryChart";

const chartActions: { type: string; [key: string]: unknown }[] = [];
const chartHandlers: Record<string, (p: unknown) => void> = {};

vi.mock("echarts/core", () => ({
  use: vi.fn(),
  init: vi.fn(() => ({
    on: (event: string, handler: (p: unknown) => void) => {
      chartHandlers[event] = handler;
    },
    off: vi.fn(),
    dispose: vi.fn(),
    resize: vi.fn(),
    setOption: vi.fn(),
    dispatchAction: vi.fn((action: { type: string; [key: string]: unknown }) => {
      chartActions.push(action);
    }),
    getOption: () => ({ series: [{ name: "avg" }, { name: "limit-lines" }] }),
  })),
}));

vi.mock("echarts/charts", () => ({ LineChart: {} }));
vi.mock("echarts/components", () => ({
  BrushComponent: {},
  GridComponent: {},
  MarkAreaComponent: {},
  MarkLineComponent: {},
  MarkPointComponent: {},
  TooltipComponent: {},
}));
vi.mock("echarts/renderers", () => ({ CanvasRenderer: {} }));

describe("SF-M45 TelemetryHistoryChart", () => {
  beforeAll(() => {
    vi.stubGlobal(
      "ResizeObserver",
      class {
        observe() {}
        disconnect() {}
      },
    );
  });

  afterEach(() => {
    cleanup();
    chartActions.length = 0;
    for (const key of Object.keys(chartHandlers)) delete chartHandlers[key];
  });

  it("setOption arms takeGlobalCursor and brushEnd clears areas before callback", async () => {
    const { TelemetryHistoryChart } = await import("@/components/telemetry/TelemetryHistoryChart");
  const onBrushEnd = vi.fn();
    const handleRef = { current: null as TelemetryHistoryChartHandle | null };
    render(
      <TelemetryHistoryChart
        chartHandleRef={handleRef}
        option={{ series: [] }}
        onBrushEnd={onBrushEnd}
        onPointClick={() => {}}
      />,
    );
    expect(chartActions.some((a) => a.type === "takeGlobalCursor")).toBe(true);
    act(() => {
      chartHandlers.brushEnd?.({
        areas: [{ coordRange: [1, 2] }],
      });
    });
    expect(chartActions.some((a) => a.type === "brush" && Array.isArray(a.areas) && a.areas.length === 0)).toBe(
      true,
    );
    expect(onBrushEnd).toHaveBeenCalledWith([1, 2]);
  });

  it("showTipAtCategoryIndex dispatches showTip on avg series", async () => {
    const { TelemetryHistoryChart } = await import("@/components/telemetry/TelemetryHistoryChart");
    function Probe() {
      const handleRef = useRef<TelemetryHistoryChartHandle | null>(null);
      return (
        <>
          <TelemetryHistoryChart
            chartHandleRef={handleRef}
            option={{ series: [] }}
            onBrushEnd={() => {}}
            onPointClick={() => {}}
          />
          <button
            type="button"
            data-testid="tip"
            onClick={() => {
              handleRef.current?.showTipAtCategoryIndex(3);
              handleRef.current?.showTipAtCategoryIndex(null);
            }}
          />
        </>
      );
    }
    const { getByTestId } = render(<Probe />);
    act(() => {
      getByTestId("tip").click();
    });
    expect(chartActions).toContainEqual(
      expect.objectContaining({ type: "showTip", seriesIndex: 0, dataIndex: 3 }),
    );
    expect(chartActions.some((a) => a.type === "hideTip")).toBe(true);
  });
});