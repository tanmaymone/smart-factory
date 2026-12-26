"use client";

import { useEffect, useImperativeHandle, useRef, type RefObject } from "react";
import * as echarts from "echarts/core";
import { LineChart } from "echarts/charts";
import {
  BrushComponent,
  GridComponent,
  MarkAreaComponent,
  MarkLineComponent,
  MarkPointComponent,
  TooltipComponent,
} from "echarts/components";
import { CanvasRenderer } from "echarts/renderers";
import type { EChartsOption } from "echarts";

echarts.use([
  LineChart,
  GridComponent,
  TooltipComponent,
  MarkLineComponent,
  MarkAreaComponent,
  MarkPointComponent,
  BrushComponent,
  CanvasRenderer,
]);

export type TelemetryHistoryChartHandle = {
  showTipAtCategoryIndex: (dataIndex: number | null) => void;
};

export function TelemetryHistoryChart({
  chartHandleRef,
  option,
  onBrushEnd,
  onPointClick,
}: {
  chartHandleRef: RefObject<TelemetryHistoryChartHandle | null>;
  option: EChartsOption | null;
  onBrushEnd: (coordRange: [number, number]) => void;
  onPointClick: (dataIndex: number) => void;
}) {
  const rootRef = useRef<HTMLDivElement>(null);
  const chartRef = useRef<echarts.ECharts | null>(null);
  const onBrushEndRef = useRef(onBrushEnd);
  onBrushEndRef.current = onBrushEnd;
  const onPointClickRef = useRef(onPointClick);
  onPointClickRef.current = onPointClick;

  useImperativeHandle(
    chartHandleRef,
    () => ({
      showTipAtCategoryIndex(dataIndex: number | null) {
        const chart = chartRef.current;
        if (!chart) return;
        if (dataIndex == null) {
          chart.dispatchAction({ type: "hideTip" });
          return;
        }
        const series = (chart.getOption().series ?? []) as { name?: string }[];
        const avgIndex = series.findIndex((s) => s.name === "avg");
        chart.dispatchAction({
          type: "showTip",
          seriesIndex: avgIndex >= 0 ? avgIndex : 0,
          dataIndex,
        });
      },
    }),
    [],
  );

  useEffect(() => {
    const el = rootRef.current;
    if (!el) return;
    const chart = echarts.init(el, undefined, { renderer: "canvas" });
    chartRef.current = chart;
    const onBrush = (params: unknown) => {
      const brushParams = params as { areas?: { coordRange?: number[] }[] };
      const area = brushParams.areas?.[0];
      if (!area?.coordRange || area.coordRange.length < 2) return;
      chart.dispatchAction({ type: "brush", areas: [] });
      onBrushEndRef.current([area.coordRange[0]!, area.coordRange[1]!] as [number, number]);
    };
    const onClick = (params: { dataIndex?: number }) => {
      if (typeof params.dataIndex === "number") {
        onPointClickRef.current(params.dataIndex);
      }
    };
    chart.on("brushEnd", onBrush);
    chart.on("click", onClick);
    const ro = new ResizeObserver(() => chart.resize());
    ro.observe(el);
    return () => {
      ro.disconnect();
      chart.off("brushEnd", onBrush);
      chart.off("click", onClick);
      chart.dispose();
      chartRef.current = null;
    };
  }, []);

  useEffect(() => {
    const chart = chartRef.current;
    if (!chart || !option) return;
    chart.setOption(option, { notMerge: true });
    chart.dispatchAction({
      type: "takeGlobalCursor",
      key: "brush",
      brushOption: { brushType: "lineX", brushMode: "single" },
    });
  }, [option]);

  return <div ref={rootRef} className="h-[280px] w-full min-w-0" role="img" aria-label="Telemetry history chart" />;
}