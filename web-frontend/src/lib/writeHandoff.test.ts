import { describe, expect, it } from "vitest";
import { resolveWriteHandoffRow } from "@/lib/writeHandoff";
import type { TagMapping } from "@/lib/types";

const baseTag: TagMapping = {
  id: "tag-1",
  siteId: "INDORE",
  lineId: "LINE-01",
  tagCode: "MV1",
  description: "",
  protocol: "OPC_UA",
  endpointUrl: "opc.tcp://localhost",
  externalAddress: "ns=1;s=1",
  writable: true,
  critical: false,
  lifecycle: "ACTIVE",
  dataType: "FLOAT",
  minValue: 0,
  maxValue: 100,
  deadband: 0.1,
  unit: "%",
  warningLow: null,
  warningHigh: null,
  criticalLow: null,
  criticalHigh: null,
  interlockRuleKey: null,
};

describe("SF-CRIT write handoff", () => {
  it("passes critical from registry onto WriteCommandModal row", () => {
    const criticalTag = { ...baseTag, critical: true };
    const { row, blockReason } = resolveWriteHandoffRow({
      tagCode: "MV1",
      registry: [criticalTag],
      liveSamples: {},
      siteLifecycle: "ACTIVE",
      lineLifecycle: "ACTIVE",
    });
    expect(blockReason).toBeNull();
    expect(row?.critical).toBe(true);
  });
});