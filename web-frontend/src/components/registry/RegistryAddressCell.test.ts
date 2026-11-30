// SF-REGISTRY-ADDR-003
import { createElement } from "react";
import { renderToStaticMarkup } from "react-dom/server";
import { describe, expect, it } from "vitest";
import { RegistryAddressCell } from "@/components/registry/RegistryAddressCell";

const PROSYS = "nsu=http://www.prosysopc.com/OPCUA/SimulationNodes/;i=1007";

describe("RegistryAddressCell", () => {
  it("SF-REGISTRY-ADDR-003: places the copy control after the address text", () => {
    const html = renderToStaticMarkup(createElement(RegistryAddressCell, { address: PROSYS }));
    const textAt = html.indexOf("SimulationNodes");
    const copyAt = html.indexOf("Copy address");
    expect(textAt).toBeGreaterThan(-1);
    expect(copyAt).toBeGreaterThan(textAt);
    expect(html).not.toContain("max-w-[14rem]");
    expect(html).toContain("whitespace-nowrap");
  });
});
