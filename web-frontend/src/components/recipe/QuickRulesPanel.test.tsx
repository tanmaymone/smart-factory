// @vitest-environment jsdom
import { cleanup, render, screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { afterEach, describe, expect, it, vi } from "vitest";
import { QuickRulesPanel } from "@/components/recipe/QuickRulesPanel";

const createQuickRule = vi.fn();

vi.mock("@/lib/recipeApi", () => ({
  createQuickRule: (...args: unknown[]) => createQuickRule(...args),
}));

describe("QuickRulesPanel SF-M69", () => {
  afterEach(() => {
    cleanup();
    vi.clearAllMocks();
  });

  it("shows success and calls onCreated with API response", async () => {
    const user = userEvent.setup();
    const onCreated = vi.fn();
    createQuickRule.mockResolvedValue({
      recipeId: "r1",
      recipeVersionId: "v1",
      versionStatus: "DRAFT",
      phaseId: "p1",
      ruleId: "rule1",
      ruleKey: "qr-SENSOR-1",
      executionMode: "PROPOSE_COMMAND",
      approvalRequired: true,
    });

    render(
      <QuickRulesPanel
        siteId="INDORE"
        lineId="LINE-01"
        sensorTags={["SENSOR_A"]}
        writableTags={["SP_TAG"]}
        onCreated={onCreated}
      />,
    );

    await user.click(screen.getByRole("button", { name: /save quick rule/i }));

    await waitFor(() => expect(onCreated).toHaveBeenCalledOnce());
    expect(screen.getByTestId("quick-rule-success")).toHaveTextContent("qr-SENSOR-1");
    expect(createQuickRule).toHaveBeenCalledWith(
      expect.objectContaining({
        siteId: "INDORE",
        lineId: "LINE-01",
        sensorTagCode: "SENSOR_A",
        targetTagCode: "SP_TAG",
      }),
    );
  });

  it("surfaces API errors", async () => {
    const user = userEvent.setup();
    createQuickRule.mockRejectedValue({ code: "TAG_NOT_ACTIVE", message: "Sensor tag is not ACTIVE" });

    render(
      <QuickRulesPanel
        siteId="INDORE"
        lineId="LINE-01"
        sensorTags={["SENSOR_A"]}
        writableTags={["SP_TAG"]}
        onCreated={() => {}}
      />,
    );

    await user.click(screen.getByRole("button", { name: /save quick rule/i }));

    await waitFor(() =>
      expect(screen.getByRole("alert")).toHaveTextContent("TAG_NOT_ACTIVE"),
    );
  });
});