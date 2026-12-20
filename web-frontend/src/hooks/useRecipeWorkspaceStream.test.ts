// @vitest-environment jsdom
import { describe, expect, it, vi, beforeEach } from "vitest";
import { renderHook } from "@testing-library/react";
import { mergeLiveSignalPatch } from "@/hooks/useRecipeWorkspaceStream";

const subscribeMock = vi.fn((_handlers: unknown) => () => {});

vi.mock("@/lib/telemetryStreamHub", () => ({
  subscribeTelemetryStream: (handlers: unknown) => subscribeMock(handlers),
}));

vi.mock("@/lib/recipeApi", () => ({
  fetchLiveRecipeSignals: vi.fn(() =>
    Promise.resolve({ signals: [{ tagCode: "T1", status: "VALID", value: 1, unit: "C", d1: null, d2: null, r2: null, sampleCount: 1, windowSec: 60, valid: true, lastSampleAt: null, resetReason: null }] }),
  ),
}));

describe("useRecipeWorkspaceStream", () => {
  beforeEach(() => {
    subscribeMock.mockClear();
  });

  it("SF-M6R subscribes once per hook mount", async () => {
    const { useRecipeWorkspaceStream: useStream } = await import("@/hooks/useRecipeWorkspaceStream");
    renderHook(() =>
      useStream("INDORE", "LINE-01", true, {
        onSignalsLoaded: vi.fn(),
      }),
    );
    expect(subscribeMock).toHaveBeenCalledTimes(1);
  });

  it("mergeLiveSignalPatch preserves unit from prior REST row", () => {
    const merged = mergeLiveSignalPatch(
      [
        {
          tagCode: "T1",
          unit: "bar",
          status: "VALID",
          value: 1,
          d1: null,
          d2: null,
          r2: null,
          sampleCount: 5,
          windowSec: 60,
          valid: true,
          lastSampleAt: null,
          resetReason: null,
        },
      ],
      [
        {
          tagCode: "T1",
          status: "VALID",
          value: 2,
          d1: 0.1,
          d2: null,
          r2: 0.9,
          sampleCount: 6,
          windowSec: 60,
          valid: true,
          resetReason: null,
        },
      ],
    );
    expect(merged[0]?.unit).toBe("bar");
    expect(merged[0]?.value).toBe(2);
  });
});