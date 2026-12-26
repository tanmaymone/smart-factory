import { describe, expect, it } from "vitest";
import { buildBatchRows } from "@/lib/onboardingBatch";
import {
  commissionScopeFullyActive,
  commissionTargetCodes,
  commissionTargetTags,
} from "@/lib/registryCommission";
import type { TagMapping } from "@/lib/types";

describe("SF-M35 registry commission", () => {
  const endpoint = "opc.tcp://localhost:53530/OPCUA/SimulationServer";

  it("selects only OPC UA tags stamped with the tested endpoint", () => {
    const tags = [
      { tagCode: "A", protocol: "OPC_UA", endpointUrl: endpoint } as TagMapping,
      { tagCode: "B", protocol: "S7", endpointUrl: endpoint } as TagMapping,
      { tagCode: "C", protocol: "OPC_UA", endpointUrl: "opc.tcp://other:4840" } as TagMapping,
    ];
    expect(commissionTargetTags(tags, endpoint).map((row) => row.tagCode)).toEqual(["A"]);
    expect(commissionTargetCodes(tags, endpoint)).toEqual(["A"]);
  });

  it("reports fully active only when parents and all targets are ACTIVE", () => {
    const targets = [
      { lifecycle: "ACTIVE" } as TagMapping,
      { lifecycle: "ACTIVE" } as TagMapping,
    ];
    expect(commissionScopeFullyActive("ACTIVE", "ACTIVE", targets)).toBe(true);
    expect(commissionScopeFullyActive("DRAFT", "ACTIVE", targets)).toBe(false);
    expect(commissionScopeFullyActive("ACTIVE", "ACTIVE", [{ lifecycle: "DRAFT" } as TagMapping])).toBe(false);
  });

  it("blocks ACTIVE address edits without a GOOD probe", () => {
    const existing: TagMapping = {
      id: "1",
      siteId: "SITE",
      lineId: "LINE",
      tagCode: "TEMP",
      description: "",
      protocol: "OPC_UA",
      endpointUrl: endpoint,
      externalAddress: "ns=1;i=1",
      dataType: "FLOAT",
      unit: "",
      writable: false,
      minValue: null,
      maxValue: null,
      deadband: 0,
      warningLow: null,
      warningHigh: null,
      criticalLow: null,
      criticalHigh: null,
      interlockRuleKey: null,
      critical: false,
      lifecycle: "ACTIVE",
    };
    const built = buildBatchRows(
      [
        {
          ...existing,
          externalAddress: "ns=1;i=2",
        },
      ],
      { siteId: "SITE", lineId: "LINE", endpointUrl: endpoint, securityMode: "None" },
      { TEMP: existing },
      {},
    );
    expect(built.rows).toBeNull();
    expect(built.error).toMatch(/Probe TEMP/);
  });
});