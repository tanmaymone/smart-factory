import { describe, expect, it } from "vitest";
import { resolveMvFreshness, resolveMvWritability } from "@/lib/mvTagStatus";
import type { LatestTagState, TagMapping } from "@/lib/types";

const baseTag: TagMapping = {
  id: "t1",
  siteId: "S",
  lineId: "L",
  tagCode: "MV1",
  description: "",
  protocol: "OPC_UA",
  endpointUrl: "opc://x",
  externalAddress: "a",
  dataType: "FLOAT",
  unit: null,
  writable: true,
  minValue: 0,
  maxValue: 100,
  deadband: 0.1,
  warningLow: null,
  warningHigh: null,
  criticalLow: null,
  criticalHigh: null,
  interlockRuleKey: null,
  critical: false,
  lifecycle: "ACTIVE",
};

const sample: LatestTagState = {
  siteId: "S",
  lineId: "L",
  tagCode: "MV1",
  value: 1,
  quality: "GOOD",
  timestamp: null,
  severity: "NONE",
  direction: null,
  alarmFrozen: false,
  alarmValue: null,
  alarmTimestamp: null,
  stale: false,
  ageMs: 1000,
  nodeWritable: true,
};

describe("mvTagStatus SF-M68", () => {
  it("marks OFFLINE edge as STALE even when sample not stale", () => {
    const r = resolveMvFreshness(baseTag, { ...sample, stale: false }, "ACTIVE", "ACTIVE", {
      siteId: "S",
      status: "OFFLINE",
      stale: true,
    } as never);
    expect(r.freshness).toBe("STALE");
    expect(r.title).toContain("EDGE_OFFLINE");
  });

  it("keeps LIVE when edge is IDLE", () => {
    const r = resolveMvFreshness(baseTag, sample, "ACTIVE", "ACTIVE", {
      siteId: "S",
      status: "IDLE",
      stale: false,
    } as never);
    expect(r.freshness).toBe("LIVE");
  });

  it("read-only when registry or node not writable", () => {
    expect(resolveMvWritability({ ...baseTag, writable: false }, sample)).toBe("READ-ONLY");
    expect(resolveMvWritability(baseTag, { ...sample, nodeWritable: false })).toBe("READ-ONLY");
    expect(resolveMvWritability(baseTag, sample)).toBe("WRITABLE");
  });
});