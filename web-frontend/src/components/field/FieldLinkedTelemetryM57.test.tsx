// @vitest-environment jsdom
import { cleanup, render, screen } from "@testing-library/react";
import { afterEach, describe, expect, it } from "vitest";
import { RoundEnterTab } from "@/components/field/RoundEnterTab";
import type { EquipmentByQrResponse } from "@/lib/logbookTypes";

const equipment: EquipmentByQrResponse = {
  id: "eq-1",
  siteId: "INDORE",
  lineId: "LINE-01",
  siteName: "Indore",
  lineName: "Line 1",
  areaName: "Boiler",
  businessId: "EQ-100",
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
      maxValue: 15,
      active: true,
      linkedTagId: "tag-1",
      linkedTagCode: "PRESSURE_A",
      discrepancyDelta: 2,
      liveTelemetry: {
        tagId: "tag-1",
        tagCode: "PRESSURE_A",
        liveValue: 10,
        liveNumericValue: 10,
        liveQuality: "GOOD",
        liveTimestamp: new Date().toISOString(),
        ageMs: 1000,
        stale: false,
        staleReason: null,
        discrepancyDelta: 2,
        discrepancyFlag: false,
        discrepancySuppressedReason: null,
      },
    },
  ],
};

describe("SF-M57 field linked telemetry", () => {
  afterEach(() => cleanup());

  it("shows live strip when liveTelemetry is present", () => {
    render(<RoundEnterTab equipment={equipment} qrToken="tok-abc" />);
    expect(screen.getByText("PRESSURE_A")).toBeInTheDocument();
    expect(screen.getByText("Refresh live")).toBeInTheDocument();
  });
});