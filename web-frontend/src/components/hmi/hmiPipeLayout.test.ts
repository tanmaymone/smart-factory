import { describe, expect, it } from "vitest";
import { hmiPipeLayout } from "@/components/hmi/hmiSymbols";

describe("hmiPipeLayout", () => {
  it("SF-M72: horizontal pipe spans full element width", () => {
    const wide = hmiPipeLayout(320, 16, "NONE", 2);
    expect(wide.line.x1).toBeLessThan(10);
    expect(wide.line.x2).toBeGreaterThan(300);

    const narrow = hmiPipeLayout(24, 24, "NONE", 2);
    expect(narrow.line.x2 - narrow.line.x1).toBeLessThan(wide.line.x2 - wide.line.x1);
  });

  it("adds one arrow at the flow end on horizontal pipes", () => {
    const layout = hmiPipeLayout(160, 16, "ONE", 2);
    expect(layout.heads).toHaveLength(1);
    expect(layout.line.x2).toBeLessThan(160);
  });
});