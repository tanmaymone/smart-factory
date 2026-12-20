import { describe, expect, it } from "vitest";
import {
  createGroupCondition,
  normalizeConditionForEdit,
} from "@/lib/recipeRuleAst";

describe("recipeRuleAst", () => {
  it("SF-M6R normalizeConditionForEdit wraps legacy root predicates in ALL", () => {
    const legacy = {
      type: "PREDICATE" as const,
      metric: "VALUE" as const,
      tagCode: "T1",
      operator: "GT" as const,
      threshold: 1,
      low: null,
      high: null,
      minR2: null,
    };
    const normalized = normalizeConditionForEdit(legacy);
    expect(normalized).toEqual({ type: "ALL", conditions: [legacy] });
  });

  it("normalizeConditionForEdit preserves existing groups", () => {
    const group = createGroupCondition("ANY");
    expect(normalizeConditionForEdit(group)).toBe(group);
  });
});