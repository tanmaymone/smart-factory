import { afterEach, describe, expect, it, vi } from "vitest";
import {
  getTelemetryStreamStatus,
  setTelemetryStreamScope,
  subscribeTelemetryStream,
} from "@/lib/telemetryStreamHub";

vi.mock("@/lib/streamSession", () => ({
  connectTelemetryStream: vi.fn(() => ({
    abort: vi.fn(),
  })),
}));

const { connectTelemetryStream } = await import("@/lib/streamSession");

describe("SF-M18 telemetry stream hub", () => {
  afterEach(() => {
    setTelemetryStreamScope("", "", false);
    vi.mocked(connectTelemetryStream).mockClear();
  });

  it("SF-M6R fans out RECIPE_EVENT to all subscribers", () => {
    setTelemetryStreamScope("INDORE", "LINE-01", true);
    const first = vi.fn();
    const second = vi.fn();
    const releaseFirst = subscribeTelemetryStream({ onRecipeEvent: first });
    const releaseSecond = subscribeTelemetryStream({ onRecipeEvent: second });
    const handlers = vi.mocked(connectTelemetryStream).mock.calls[0]?.[2];
    const frame = {
      siteId: "INDORE",
      lineId: "LINE-01",
      recipeId: "r1",
      recipeVersionId: "v1",
      capturedAt: "2026-01-01T00:00:00Z",
      eventType: "EXECUTION" as const,
      live: null,
      notLiveReason: null,
      outcome: "AUTO_DISPATCHED",
      commandId: "c1",
      signals: null,
      recipeCode: null,
      detail: null,
    };
    handlers?.onRecipeEvent?.(frame);
    expect(first).toHaveBeenCalledWith(frame);
    expect(second).toHaveBeenCalledWith(frame);
    releaseFirst();
    releaseSecond();
  });

  it("keeps scope session when subscribers detach and reattach", () => {
    setTelemetryStreamScope("INDORE", "LINE-01", true);
    expect(connectTelemetryStream).toHaveBeenCalledTimes(1);

    const onStatus = vi.fn();
    const release = subscribeTelemetryStream({ onStatus });
    expect(onStatus).toHaveBeenCalledWith("connecting");
    release();

    setTelemetryStreamScope("INDORE", "LINE-01", true);
    expect(connectTelemetryStream).toHaveBeenCalledTimes(1);
    expect(getTelemetryStreamStatus()).toBe("connecting");
  });
});