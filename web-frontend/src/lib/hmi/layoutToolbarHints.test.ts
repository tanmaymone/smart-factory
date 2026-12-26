import { describe, expect, it } from "vitest";
import {
  layoutAlignHint,
  layoutDistributeHint,
  layoutMatchHint,
  layoutZHint,
} from "@/lib/hmi/layoutToolbarHints";

describe("layoutToolbarHints", () => {
  it("align requires two widgets", () => {
    expect(layoutAlignHint("left", 2)).toBeNull();
    expect(layoutAlignHint("center", 1)).toMatch(/one more/i);
    expect(layoutAlignHint("right", 0)).toMatch(/at least two/i);
  });

  it("distribute requires three widgets", () => {
    expect(layoutDistributeHint("horizontal", 3)).toBeNull();
    expect(layoutDistributeHint("vertical", 2)).toMatch(/one more/i);
    expect(layoutDistributeHint("horizontal", 0)).toMatch(/at least three/i);
  });

  it("match requires two widgets", () => {
    expect(layoutMatchHint(2)).toBeNull();
    expect(layoutMatchHint(1)).toMatch(/one more/i);
  });

  it("z-order requires one widget", () => {
    expect(layoutZHint("front", 1)).toBeNull();
    expect(layoutZHint("bwd", 0)).toMatch(/select a widget/i);
  });
});