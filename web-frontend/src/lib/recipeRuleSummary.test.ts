import { describe, expect, it } from "vitest";
import { formatRuleSummaryBanner } from "@/lib/recipeRuleSummary";

describe("SF-M6R recipeRuleSummary", () => {
  it("formats simple VALUE predicate and action", () => {
    const banner = formatRuleSummaryBanner({
      condition: {
        type: "PREDICATE",
        metric: "VALUE",
        tagCode: "TEMPERATURE",
        operator: "GT",
        threshold: 180,
        low: null,
        high: null,
        minR2: null,
      },
      action: { targetTagCode: "TEMPERATURE", targetValue: 100, maxDeltaPerCommand: null },
    });
    expect(banner).toBe("WHEN VALUE(TEMPERATURE) > 180 → SET TEMPERATURE = 100");
  });

  it("formats nested ALL groups", () => {
    const banner = formatRuleSummaryBanner({
      condition: {
        type: "ALL",
        conditions: [
          {
            type: "PREDICATE",
            metric: "VALUE",
            tagCode: "A",
            operator: "GT",
            threshold: 1,
            low: null,
            high: null,
            minR2: null,
          },
          {
            type: "ANY",
            conditions: [
              {
                type: "PREDICATE",
                metric: "D1",
                tagCode: "B",
                operator: "LT",
                threshold: -0.5,
                low: null,
                high: null,
                minR2: null,
              },
              {
                type: "PREDICATE",
                metric: "D2",
                tagCode: "C",
                operator: "GTE",
                threshold: 0,
                low: null,
                high: null,
                minR2: null,
              },
            ],
          },
        ],
      },
      action: { targetTagCode: "MV", targetValue: 50, maxDeltaPerCommand: null },
    });
    expect(banner).toContain("VALUE(A) > 1 AND");
    expect(banner).toContain("D1(B) < -0.5 OR D2(C) >= 0");
    expect(banner).toContain("→ SET MV = 50");
  });

  it("formats BETWEEN and D2 metrics", () => {
    const banner = formatRuleSummaryBanner({
      condition: {
        type: "PREDICATE",
        metric: "D2",
        tagCode: "PRESSURE",
        operator: "BETWEEN",
        threshold: null,
        low: 0,
        high: 2,
        minR2: 0.8,
      },
      action: { targetTagCode: "SP", targetValue: 1, maxDeltaPerCommand: null },
    });
    expect(banner).toBe("WHEN D2(PRESSURE) between 0 and 2 → SET SP = 1");
  });

  it("uses INT formatting without decimal", () => {
    const banner = formatRuleSummaryBanner({
      condition: {
        type: "PREDICATE",
        metric: "VALUE",
        tagCode: "COUNT",
        operator: "GTE",
        threshold: 10,
        low: null,
        high: null,
        minR2: null,
      },
      action: { targetTagCode: "COUNT", targetValue: 5, maxDeltaPerCommand: null },
      targetTagDataType: "INT",
    });
    expect(banner).toContain("→ SET COUNT = 5");
    expect(banner).not.toContain("5.0");
  });

  it("shows incomplete placeholders when condition or action missing", () => {
    expect(
      formatRuleSummaryBanner({ condition: null, action: null }),
    ).toBe("WHEN (incomplete condition) → SET … = …");
  });
});