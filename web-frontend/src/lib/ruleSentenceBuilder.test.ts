import { describe, expect, it } from "vitest";
import {
  buildConditionFromSentence,
  canRoundTripToSentence,
  SENTENCE_ADVANCED_DEFAULTS,
  type RuleSentenceForm,
} from "@/lib/ruleSentenceBuilder";

describe("SF-M69 ruleSentenceBuilder", () => {
  const baseForm = (): RuleSentenceForm => ({
    sensorTagCode: "REACTOR_TEMP_C",
    comparator: "ABOVE",
    threshold: 80,
    dwellSeconds: 5,
    targetTagCode: "REACTOR_TEMP_SP",
    targetValue: 45,
    executionMode: "SHADOW",
    cooldownSeconds: SENTENCE_ADVANCED_DEFAULTS.cooldownSeconds,
    maxDeltaPerCommand: null,
    maxAutoCommandsPerHour: null,
    maxAutoCommandsPerBatch: null,
  });

  it("serializes above threshold into VALUE GT", () => {
    const condition = buildConditionFromSentence(baseForm());
    expect(condition).toMatchObject({
      type: "PREDICATE",
      metric: "VALUE",
      operator: "GT",
      threshold: 80,
    });
  });

  it("serializes below threshold into VALUE LT", () => {
    const condition = buildConditionFromSentence({ ...baseForm(), comparator: "BELOW", threshold: 60 });
    expect(condition).toMatchObject({ metric: "VALUE", operator: "LT", threshold: 60 });
  });

  it("serializes rising 2 per min to D1 GT +(2/60)", () => {
    const condition = buildConditionFromSentence({
      ...baseForm(),
      comparator: "RISING_FASTER_THAN",
      threshold: 2,
    });
    expect(condition).toMatchObject({ metric: "D1", operator: "GT", threshold: 2 / 60 });
  });

  it("serializes falling 2 per min to D1 LT -(2/60)", () => {
    const condition = buildConditionFromSentence({
      ...baseForm(),
      comparator: "FALLING_FASTER_THAN",
      threshold: 2,
    });
    expect(condition).toMatchObject({ metric: "D1", operator: "LT", threshold: -(2 / 60) });
  });

  it("rejects PHASE_ELAPSED_SEC and untagged VALUE predicates", () => {
    const phaseOnly = canRoundTripToSentence({
      executionMode: "SHADOW",
      condition: {
        type: "PREDICATE",
        metric: "PHASE_ELAPSED_SEC",
        tagCode: "",
        operator: "GT",
        threshold: 10,
        low: null,
        high: null,
        minR2: null,
      },
      action: {
        targetTagCode: "MV",
        calculationMode: "ABSOLUTE",
        value: 1,
        proposalTtlSeconds: 300,
        reasonTemplate: "x",
        alertSeverity: null,
        alertMessage: null,
      },
    });
    expect(phaseOnly).toBe(false);
    const baseAction = {
      targetTagCode: "MV",
      calculationMode: "ABSOLUTE" as const,
      value: 1,
      proposalTtlSeconds: 300,
      reasonTemplate: "x",
      alertSeverity: null,
      alertMessage: null,
    };
    expect(
      canRoundTripToSentence({
        executionMode: "SHADOW",
        condition: {
          type: "PREDICATE",
          metric: "VALUE",
          tagCode: "",
          operator: "GT",
          threshold: 1,
          low: null,
          high: null,
          minR2: null,
        },
        action: baseAction,
      }),
    ).toBe(false);
  });

  it("rejects BETWEEN AST coercion", () => {
    const ok = canRoundTripToSentence({
      executionMode: "SHADOW",
      condition: {
        type: "PREDICATE",
        metric: "VALUE",
        tagCode: "T",
        operator: "BETWEEN",
        threshold: null,
        low: 1,
        high: 2,
        minR2: null,
      },
      action: {
        targetTagCode: "MV",
        calculationMode: "ABSOLUTE",
        value: 1,
        proposalTtlSeconds: 300,
        reasonTemplate: "x",
        alertSeverity: null,
        alertMessage: null,
      },
    });
    expect(ok).toBe(false);
  });

  it("defaults advanced cooldown to 60 with null caps", () => {
    expect(SENTENCE_ADVANCED_DEFAULTS.cooldownSeconds).toBe(60);
    expect(SENTENCE_ADVANCED_DEFAULTS.maxDeltaPerCommand).toBeNull();
  });
});