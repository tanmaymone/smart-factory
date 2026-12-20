import { describe, expect, it } from "vitest";
import {
  collectReferencedTagCodes,
  predicatesByTagCode,
} from "@/lib/recipeReferencedTags";

describe("recipeReferencedTags", () => {
  it("collects sorted unique tag codes", () => {
    const condition = {
      type: "ALL" as const,
      conditions: [
        {
          type: "PREDICATE" as const,
          metric: "VALUE" as const,
          tagCode: "B",
          operator: "GT" as const,
          threshold: 1,
          low: null,
          high: null,
          minR2: null,
        },
        {
          type: "PREDICATE" as const,
          metric: "D1" as const,
          tagCode: "A",
          operator: "LT" as const,
          threshold: 0,
          low: null,
          high: null,
          minR2: null,
        },
      ],
    };
    expect(collectReferencedTagCodes(condition)).toEqual(["A", "B"]);
  });

  it("groups predicates by tag", () => {
    const condition = {
      type: "ALL" as const,
      conditions: [
        {
          type: "PREDICATE" as const,
          metric: "VALUE" as const,
          tagCode: "T",
          operator: "GT" as const,
          threshold: 1,
          low: null,
          high: null,
          minR2: null,
        },
        {
          type: "PREDICATE" as const,
          metric: "D1" as const,
          tagCode: "T",
          operator: "LT" as const,
          threshold: 0,
          low: null,
          high: null,
          minR2: null,
        },
      ],
    };
    const map = predicatesByTagCode(condition);
    expect(map.get("T")).toHaveLength(2);
  });
});