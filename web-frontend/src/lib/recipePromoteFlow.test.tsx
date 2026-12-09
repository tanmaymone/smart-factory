// @vitest-environment jsdom
import { cleanup, render, screen } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { RecipeRulePromoteDialog } from "@/components/recipe/RecipeRulePromoteDialog";
import {
  isPromoteButtonEnabled,
  promoteDialogCanSubmit,
  promoteRequestProofFlags,
} from "@/lib/recipePromoteFlow";
import { runRecipeBacktest } from "@/lib/recipeApi";
import type { RecipeRuleResponse } from "@/lib/recipeTypes";

const fetchMock = vi.fn();

const promoteMock = vi.fn();

vi.mock("@/lib/recipeApi", async (importOriginal) => {
  const actual = await importOriginal<typeof import("@/lib/recipeApi")>();
  return {
    ...actual,
    promoteRecipeRule: (...args: unknown[]) => promoteMock(...args),
  };
});

describe("SF-M69 promote flow", () => {
  beforeEach(() => {
    vi.stubGlobal("fetch", fetchMock);
    fetchMock.mockReset();
    fetchMock.mockResolvedValue({
      ok: true,
      json: async () => ({ versionId: "ver-1", batchRunId: "batch-1", shadowOnly: true }),
    });
  });

  afterEach(() => {
    cleanup();
    promoteMock.mockReset();
    vi.unstubAllGlobals();
  });

  it("disables promote until backtest-ready rule or priorApprovedWriteAvailable", () => {
    const rule = { id: "r1", priorApprovedWriteAvailable: false };
    expect(isPromoteButtonEnabled(rule, null)).toBe(false);
    expect(isPromoteButtonEnabled(rule, "r2")).toBe(false);
    expect(isPromoteButtonEnabled(rule, "r1")).toBe(true);
    expect(isPromoteButtonEnabled({ id: "r1", priorApprovedWriteAvailable: true }, null)).toBe(true);
  });

  it("sends usePriorApprovedWrites only without fresh backtestBatchRunId", () => {
    expect(promoteRequestProofFlags("batch-1", true)).toEqual({
      backtestBatchRunId: "batch-1",
      usePriorApprovedWrites: false,
    });
    expect(promoteRequestProofFlags(null, true)).toEqual({
      backtestBatchRunId: null,
      usePriorApprovedWrites: true,
    });
    expect(promoteRequestProofFlags(null, false)).toEqual({
      backtestBatchRunId: null,
      usePriorApprovedWrites: false,
    });
    expect(promoteDialogCanSubmit(null, false)).toBe(false);
    expect(promoteDialogCanSubmit("batch-1", false)).toBe(true);
  });

  it("hits backtest URL for Test on Past Data", async () => {
    await runRecipeBacktest("ver-1", "batch-completed");
    expect(fetchMock).toHaveBeenCalledWith(
      expect.stringContaining("/api/recipes/versions/ver-1/backtest?batchRunId=batch-completed"),
      expect.objectContaining({ method: "POST" }),
    );
  });

  it("SF-M69 promote dialog posts proof flags on confirm", async () => {
    promoteMock.mockResolvedValue({});
    const rule = {
      id: "rule-1",
      priorApprovedWriteAvailable: true,
    } as RecipeRuleResponse;
    render(
      <RecipeRulePromoteDialog
        open
        versionId="ver-1"
        rule={rule}
        backtestBatchRunId={null}
        onOpenChange={() => {}}
        onPromoted={() => {}}
      />,
    );
    await userEvent.click(screen.getByTestId("confirm-promote"));
    expect(promoteMock).toHaveBeenCalledWith(
      "ver-1",
      "rule-1",
      expect.objectContaining({
        backtestBatchRunId: null,
        usePriorApprovedWrites: true,
      }),
    );
  });
});