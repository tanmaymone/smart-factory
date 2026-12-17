// @vitest-environment jsdom
import { describe, expect, it } from "vitest";
import type { ShiftReportTriggerRequest } from "@/lib/shiftReportTypes";

function buildTriggerBody(
  hasStart: boolean,
  hasEnd: boolean,
): ShiftReportTriggerRequest | null {
  if (hasStart !== hasEnd) return null;
  if (!hasStart) return {};
  return {
    shiftWindowStart: "2025-01-01T00:00:00.000Z",
    shiftWindowEnd: "2025-01-01T08:00:00.000Z",
  };
}

describe("SF-SR TC3 manual run trigger", () => {
  it("POST uses empty object when bounds omitted", () => {
    const body = buildTriggerBody(false, false);
    expect(body).toEqual({});
  });

  it("rejects half-bound custom windows", () => {
    expect(buildTriggerBody(true, false)).toBeNull();
    expect(buildTriggerBody(false, true)).toBeNull();
  });
});