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