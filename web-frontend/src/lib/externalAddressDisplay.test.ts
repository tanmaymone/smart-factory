// SF-REGISTRY-ADDR-001
import { describe, expect, it } from "vitest";
import { middleTruncateExternalAddress } from "@/lib/externalAddressDisplay";

const PROSYS =
  "nsu=http://www.prosysopc.com/OPCUA/SimulationNodes/;i=1007";

describe("middleTruncateExternalAddress", () => {
  it("SF-REGISTRY-ADDR-001: preserves prefix and suffix for long nsu= URIs", () => {
    const out = middleTruncateExternalAddress(PROSYS, { maxLength: 44 });
    expect(out.length).toBeLessThanOrEqual(44);
    expect(out.startsWith("nsu=")).toBe(true);
    expect(out.endsWith(";i=1007")).toBe(true);
    expect(out).toContain("…");
    expect(out).toContain("SimulationNodes");
  });

  it("SF-REGISTRY-ADDR-002: leaves short addresses unchanged", () => {
    const short = "ns=3;i=1001";
    expect(middleTruncateExternalAddress(short)).toBe(short);
  });
});