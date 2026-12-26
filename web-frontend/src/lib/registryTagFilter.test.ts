// SF-REGISTRY-FILTER-001
import { describe, expect, it } from "vitest";
import { filterRegistryTags } from "@/lib/registryTagFilter";
import type { TagMapping } from "@/lib/types";

function tag(overrides: Partial<TagMapping>): TagMapping {
  return {
    id: "1",
    siteId: "SITE",
    lineId: "LINE-01",
    tagCode: "TEMP_1",
    description: "Reactor temperature",
    protocol: "OPC_UA",
    endpointUrl: "opc.tcp://localhost",
    externalAddress: "ns=1;i=1",
    dataType: "FLOAT",
    unit: "C",
    writable: false,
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
    ...overrides,
  };
}

describe("filterRegistryTags", () => {
  const rows = [
    tag({ id: "1", tagCode: "TEMP_1", lifecycle: "ACTIVE" }),
    tag({ id: "2", tagCode: "FLOW_2", description: "Line flow", lifecycle: "DRAFT" }),
  ];

  it("SF-REGISTRY-FILTER-001: filters by search query on code and description", () => {
    const filtered = filterRegistryTags(rows, {
      searchQuery: "flow",
      lifecycleFilter: "all",
    });
    expect(filtered).toHaveLength(1);
    expect(filtered[0]?.tagCode).toBe("FLOW_2");
  });

  it("SF-REGISTRY-FILTER-002: filters by lifecycle", () => {
    const filtered = filterRegistryTags(rows, {
      searchQuery: "",
      lifecycleFilter: "DRAFT",
    });
    expect(filtered).toHaveLength(1);
    expect(filtered[0]?.tagCode).toBe("FLOW_2");
  });
});