import { describe, expect, it } from "vitest";
import { deriveTelemetryFeedState } from "@/lib/telemetryDisplay";
import type { EdgeHealthState } from "@/lib/types";

function idleEdge(): EdgeHealthState {
  return {
    siteId: "INDORE",
    status: "IDLE",
    stale: false,
    phase: "IDLE",
    plcConnected: false,
    appliedVersion: 5,
    activeProtocol: "OPC_UA",
    endpointUrl: "opc.tcp://localhost",
    bufferedMessagesCount: 0,
    bufferMaxCapacity: 10000,
    bufferUtilizationPercent: 0,
    bufferDroppedCount: 0,
    bufferLastDroppedAt: null,
    timestamp: "2026-11-29T10:00:00.000Z",
    lastReceivedAt: "2026-11-29T10:00:00.100Z",
    heartbeatAgeMs: 1000,
  };
}

describe("SF-M35 telemetry feed state", () => {
  it("keeps an ACTIVE tag under a DRAFT site pending activation", () => {
    expect(
      deriveTelemetryFeedState({
        siteLifecycle: "DRAFT",
        lineLifecycle: "ACTIVE",
        tagLifecycle: "ACTIVE",
        hasSample: false,
      }),
    ).toBe("pendingActivation");
  });

  it("labels a live tag with no sample as no data yet and keeps UNCERTAIN distinct", () => {
    expect(
      deriveTelemetryFeedState({
        siteLifecycle: "ACTIVE",
        lineLifecycle: "ACTIVE",
        tagLifecycle: "ACTIVE",
        hasSample: false,
      }),
    ).toBe("noDataYet");
    expect(
      deriveTelemetryFeedState({
        siteLifecycle: "ACTIVE",
        lineLifecycle: "ACTIVE",
        tagLifecycle: "ACTIVE",
        hasSample: true,
        quality: "UNCERTAIN",
      }),
    ).toBe("uncertain");
    expect(
      deriveTelemetryFeedState({
        siteLifecycle: "ACTIVE",
        lineLifecycle: "ACTIVE",
        tagLifecycle: "ACTIVE",
        hasSample: true,
        quality: "BAD",
      }),
    ).toBe("bad");
  });
});

describe("SF-M44 telemetry staleness feed state", () => {
  it("returns idle when edge health is IDLE even if the tag is marked stale", () => {
    expect(
      deriveTelemetryFeedState({
        siteLifecycle: "ACTIVE",
        lineLifecycle: "ACTIVE",
        tagLifecycle: "ACTIVE",
        hasSample: true,
        quality: "GOOD",
        stale: true,
        staleReason: "EDGE_OFFLINE",
        edgeHealth: idleEdge(),
      }),
    ).toBe("idle");
  });

  it("maps EDGE_OFFLINE staleness to edgeOffline while keeping GOOD quality path otherwise", () => {
    expect(
      deriveTelemetryFeedState({
        siteLifecycle: "ACTIVE",
        lineLifecycle: "ACTIVE",
        tagLifecycle: "ACTIVE",
        hasSample: true,
        quality: "GOOD",
        stale: true,
        staleReason: "EDGE_OFFLINE",
        edgeHealth: {
          ...idleEdge(),
          status: "OFFLINE",
          stale: true,
          phase: "UP",
        },
      }),
    ).toBe("edgeOffline");
    expect(
      deriveTelemetryFeedState({
        siteLifecycle: "ACTIVE",
        lineLifecycle: "ACTIVE",
        tagLifecycle: "ACTIVE",
        hasSample: true,
        quality: "GOOD",
        stale: true,
        staleReason: "TAG_EXPIRED",
      }),
    ).toBe("stale");
  });
});