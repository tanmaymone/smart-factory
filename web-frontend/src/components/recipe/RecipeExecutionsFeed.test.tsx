// @vitest-environment jsdom
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { cleanup, render, screen, waitFor } from "@testing-library/react";
import { RecipeExecutionsFeed } from "@/components/recipe/RecipeExecutionsFeed";

vi.mock("@/lib/recipeApi", () => ({
  listRecipeExecutions: vi.fn(() =>
    Promise.resolve({
      items: [
        {
          id: "e1",
          recipeId: "r1",
          recipeVersionId: "v1",
          triggeredAt: "2026-01-15T10:30:00.000Z",
          outcome: "INTERVENTION_REQUIRED",
          detail: "Circuit open",
          liveEpoch: 1,
          commandId: null,
          commandStatus: null,
          commandRejectionReason: null,
          inputVector: {},
        },
        {
          id: "e2",
          recipeId: "r1",
          recipeVersionId: "v1",
          triggeredAt: "2026-01-15T10:31:00.000Z",
          outcome: "BLOCKED_CRITICAL_TAG",
          detail: null,
          liveEpoch: 1,
          commandId: null,
          commandStatus: null,
          commandRejectionReason: null,
          inputVector: {},
        },
        {
          id: "e3",
          recipeId: "r1",
          recipeVersionId: "v1",
          triggeredAt: "2026-01-15T10:32:00.000Z",
          outcome: "AUTO_DISPATCHED",
          detail: null,
          liveEpoch: 1,
          commandId: "c1",
          commandStatus: "ACKED",
          commandRejectionReason: null,
          inputVector: {},
        },
      ],
      page: 0,
      size: 15,
      totalElements: 3,
      totalPages: 1,
    }),
  ),
}));

describe("RecipeExecutionsFeed", () => {
  beforeEach(() => {
    vi.clearAllMocks();
  });

  afterEach(() => {
    cleanup();
  });

  it("formats timestamps with site timezone and UTC title", async () => {
    render(
      <RecipeExecutionsFeed
        recipeId="r1"
        liveEpoch={1}
        siteTimezone="Asia/Kolkata"
        refreshToken={0}
      />,
    );
    await waitFor(() => {
      expect(screen.getAllByRole("time")[0]?.getAttribute("title")).toContain(
        "2026-01-15T10:30:00.000Z",
      );
    });
  });

  it("maps intervention and critical outcomes to pills", async () => {
    render(
      <RecipeExecutionsFeed
        recipeId="r1"
        liveEpoch={1}
        siteTimezone="UTC"
        refreshToken={0}
      />,
    );
    await waitFor(() => {
      expect(screen.getByText("Intervention")).toBeInTheDocument();
      expect(screen.getByText("Critical tag")).toBeInTheDocument();
    });
  });

  it("omits empty detail rows but shows non-empty detail inline", async () => {
    render(
      <RecipeExecutionsFeed
        recipeId="r1"
        liveEpoch={1}
        siteTimezone="UTC"
        refreshToken={0}
      />,
    );
    await waitFor(() => {
      expect(screen.getAllByText(/Circuit open/i).length).toBeGreaterThan(0);
    });
    expect(screen.queryByRole("columnheader", { name: /Detail/i })).not.toBeInTheDocument();
  });
});