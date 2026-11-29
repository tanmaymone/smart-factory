import { describe, expect, it } from "vitest";
import {
  bufferBarTone,
  mergeEdgeHealth,
  parseEdgeHealthEvent,
  parseEdgeHealthState,
  pickEdgeHealthForSite,
} from "@/lib/edgeHealth";
import type { EdgeHealthState } from "@/lib/types";

const online: EdgeHealthState = {
  siteId: "INDORE",
  status: "ONLINE",
  stale: false,
  phase: "UP",
  plcConnected: true,
  appliedVersion: 4,
  activeProtocol: "OPC_UA",
  endpointUrl: "opc.tcp://localhost",
  bufferedMessagesCount: 0,
  bufferMaxCapacity: 10000,
  bufferUtilizationPercent: 0,
  bufferDroppedCount: 0,
  bufferLastDroppedAt: null,
  timestamp: "2026-11-29T10:00:00.000Z",
  lastReceivedAt: "2026-11-29T10:00:05.000Z",
  heartbeatAgeMs: 5000,
};

const newerOffline: EdgeHealthState = {
  ...online,
  status: "OFFLINE",
  stale: true,
  lastReceivedAt: "2026-11-29T10:00:40.000Z",
  heartbeatAgeMs: 40_000,
};

describe("SF-M44 edge health parsing", () => {
  it("parses SSE EDGE_STATUS JSON", () => {
    const parsed = parseEdgeHealthEvent(
      JSON.stringify({
        siteId: "INDORE",
        status: "ONLINE",
        stale: false,
        phase: "UP",
        plcConnected: true,
        appliedVersion: 4,
        activeProtocol: "OPC_UA",
        endpointUrl: "opc.tcp://x",
        bufferedMessagesCount: 0,
        timestamp: "2026-11-29T10:00:00.000Z",
        lastReceivedAt: "2026-11-29T10:00:00.042Z",
        heartbeatAgeMs: 42,
      }),
    );
    expect(parsed?.siteId).toBe("INDORE");
    expect(parsed?.status).toBe("ONLINE");
  });

  it("rejects malformed payloads", () => {
    expect(parseEdgeHealthState(null)).toBeNull();
    expect(parseEdgeHealthEvent("{")).toBeNull();
  });

  it("parses buffer overflow fields with legacy fallbacks", () => {
    const parsed = parseEdgeHealthState({
      siteId: "INDORE",
      status: "ONLINE",
      stale: false,
      bufferedMessagesCount: 5,
      bufferMaxCapacity: 5,
      bufferUtilizationPercent: 100,
      bufferDroppedCount: 3,
      bufferLastDroppedAt: "2026-11-29T10:00:00Z",
    });
    expect(parsed?.bufferDroppedCount).toBe(3);
    expect(parsed?.bufferUtilizationPercent).toBe(100);
    const legacy = parseEdgeHealthState({
      siteId: "INDORE",
      status: "IDLE",
      stale: false,
      bufferedMessagesCount: 0,
    });
    expect(legacy?.bufferDroppedCount).toBe(0);
    expect(legacy?.bufferMaxCapacity).toBeNull();
  });

  it("picks site row and merges fresher lastReceivedAt", () => {
    expect(
      pickEdgeHealthForSite(
        [online, { ...online, siteId: "PUNE" }],
        "INDORE",
      )?.status,
    ).toBe("ONLINE");
    expect(mergeEdgeHealth(online, newerOffline)?.status).toBe("OFFLINE");
    expect(mergeEdgeHealth(newerOffline, online)?.status).toBe("OFFLINE");
    expect(mergeEdgeHealth(online, null)).toBe(online);
  });
});

describe("SF-M45 edge buffer bar tone", () => {
  it("escalates buffer utilization color at 50% and 80%", () => {
    expect(bufferBarTone(10)).toBe("emerald");
    expect(bufferBarTone(50)).toBe("amber");
    expect(bufferBarTone(80)).toBe("rose");
    expect(bufferBarTone(null)).toBe("emerald");
  });
});