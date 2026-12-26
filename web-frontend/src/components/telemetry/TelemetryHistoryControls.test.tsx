// @vitest-environment jsdom
import { cleanup, fireEvent, render, screen } from "@testing-library/react";
import { afterEach, describe, expect, it, vi } from "vitest";
import { TelemetryHistoryControls } from "@/components/telemetry/TelemetryHistoryControls";

describe("SF-M45 TelemetryHistoryControls", () => {
  afterEach(() => cleanup());

  it("range Apply commits from and to together in one callback", () => {
    const onApply = vi.fn();
    render(
      <TelemetryHistoryControls
        activePreset={null}
        fromLocal="2026-12-15T08:00"
        toLocal="2026-12-15T09:00"
        interval="1m"
        layers={{ avg: true, envelope: true, sigma: true, limits: true }}
        anomaliesOnly={false}
        zoomed={false}
        onPreset={() => {}}
        onApplyRange={onApply}
        onInterval={() => {}}
        onLayers={() => {}}
        onAnomaliesOnly={() => {}}
        onResetZoom={() => {}}
        onExport={() => {}}
      />,
    );
    fireEvent.change(screen.getByTestId("range-from"), { target: { value: "2026-12-14T08:00" } });
    fireEvent.change(screen.getByTestId("range-to"), { target: { value: "2026-12-14T09:00" } });
    fireEvent.click(screen.getByTestId("range-apply"));
    expect(onApply).toHaveBeenCalledTimes(1);
    const [from, to] = onApply.mock.calls[0]!;
    expect(from).toContain("2026-12-14");
    expect(to).toContain("2026-12-14");
    expect(new Date(from).getTime()).toBeLessThan(new Date(to).getTime());
  });
});