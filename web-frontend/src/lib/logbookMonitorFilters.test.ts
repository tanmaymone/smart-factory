import { describe, expect, it } from "vitest";
import { equipmentMatchesPill, parameterMatchesPill } from "@/lib/logbookMonitorFilters";
import type { MonitorParameterLatest } from "@/lib/logbookTypes";

function param(partial: Partial<MonitorParameterLatest>): MonitorParameterLatest {
  return {
    parameterId: "p1",
    parameterName: "T",
    unit: "C",
    unregistered: false,
    minValue: null,
    maxValue: null,
    status: "ok",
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
    ...partial,
  };
}

describe("SF-M55 monitor filter pills", () => {
  it("matches discrepancy only for registered parameters with flag", () => {
    expect(
      parameterMatchesPill(
        param({ liveTelemetry: { discrepancyFlag: true } as MonitorParameterLatest["liveTelemetry"] }),
        "discrepancy",
      ),
    ).toBe(true);
    expect(
      parameterMatchesPill(param({ unregistered: true, liveTelemetry: { discrepancyFlag: true } as MonitorParameterLatest["liveTelemetry"] }), "discrepancy"),
    ).toBe(false);
  });

  it("matches evidence NOT_OK and no_reading pills", () => {
    expect(
      parameterMatchesPill(
        param({ evidenceReview: { verdict: "NOT_OK" } as MonitorParameterLatest["evidenceReview"] }),
        "evidence_not_ok",
      ),
    ).toBe(true);
    expect(parameterMatchesPill(param({ status: "no_reading" }), "no_reading")).toBe(true);
    expect(parameterMatchesPill(param({ unregistered: true }), "unregistered")).toBe(true);
  });

  it("matches equipment when any parameter matches pill", () => {
    expect(
      equipmentMatchesPill(
        {
          equipmentId: "e1",
          siteId: "INDORE",
          lineId: "LINE-01",
          areaName: null,
          businessId: "EQ",
          qrToken: "t",
          parameters: [param({ status: "out_of_range" })],
        },
        "out_of_range",
      ),
    ).toBe(true);
  });
});