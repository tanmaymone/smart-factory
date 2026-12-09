// @vitest-environment jsdom
import { cleanup, render, screen } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { afterEach, describe, expect, it, vi } from "vitest";
import { RecipeRulesSection } from "@/components/recipe/RecipeRulesSection";
import type { RecipeRuleResponse } from "@/lib/recipeTypes";

function sampleRule(overrides: Partial<RecipeRuleResponse> = {}): RecipeRuleResponse {
  return {
    id: "rule-1",
    recipeVersionId: "ver-1",
    phaseCode: "RUN",
    priorApprovedWriteAvailable: false,
    phaseId: "phase-1",
    ruleKey: "qr-COMP_AIR_PRESS_BAR-test",
    name: "Quick rule",
    priority: 100,
    executionMode: "SHADOW",
    condition: {
      type: "PREDICATE",
      metric: "VALUE",
      tagCode: "COMP_AIR_PRESS_BAR",
      operator: "LT",
      threshold: 7.08,
      low: null,
      high: null,
      minR2: null,
    },
    action: {
      targetTagCode: "COMP_AIR_SP",
      calculationMode: "ABSOLUTE",
      value: 45,
      proposalTtlSeconds: 120,
      reasonTemplate: null,
      alertSeverity: null,
      alertMessage: null,
    },
    dwellSeconds: 0,
    cooldownSeconds: 60,
    maxDeltaPerCommand: null,
    maxAutoCommandsPerHour: null,
    maxAutoCommandsPerBatch: null,
    ownerActorId: "admin@factory.com",
    enabled: true,
    ...overrides,
  };
}

describe("RecipeRulesSection SF-M69", () => {
  afterEach(() => cleanup());

  it("shows Delete on draft versions and calls onDelete", async () => {
    const onDelete = vi.fn();
    const user = userEvent.setup();
    render(
      <RecipeRulesSection
        rules={[sampleRule()]}
        readOnly={false}
        canPromote
        backtestReadyRuleId={null}
        onAdd={() => {}}
        onEdit={() => {}}
        onPromote={() => {}}
        onBacktest={() => {}}
        onDelete={onDelete}
      />,
    );
    await user.click(screen.getByTestId("delete-qr-COMP_AIR_PRESS_BAR-test"));
    expect(onDelete).toHaveBeenCalledWith(expect.objectContaining({ id: "rule-1" }));
  });

  it("hides Delete when version is read-only", () => {
    render(
      <RecipeRulesSection
        rules={[sampleRule()]}
        readOnly
        canPromote={false}
        backtestReadyRuleId={null}
        onAdd={() => {}}
        onEdit={() => {}}
        onPromote={() => {}}
        onBacktest={() => {}}
        onDelete={() => {}}
      />,
    );
    expect(screen.queryByTestId("delete-qr-COMP_AIR_PRESS_BAR-test")).toBeNull();
  });
});