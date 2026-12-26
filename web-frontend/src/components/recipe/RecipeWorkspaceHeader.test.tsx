// @vitest-environment jsdom
import type { ComponentProps } from "react";
import { afterEach, describe, expect, it, vi } from "vitest";
import { cleanup, render, screen } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { RecipeWorkspaceHeader } from "@/components/recipe/RecipeWorkspaceHeader";
import { HelpModeProvider } from "@/components/help/HelpModeProvider";

afterEach(() => {
  cleanup();
});

const versions = [
  {
    id: "v1",
    recipeId: "r1",
    versionNumber: 1,
    status: "APPROVED" as const,
    configHash: null,
    createdBy: "",
    createdAt: "",
    approvedBy: null,
    approvedAt: null,
  },
];

function renderHeader(
  props: Partial<ComponentProps<typeof RecipeWorkspaceHeader>> = {},
) {
  return render(
    <HelpModeProvider defaultDefinitionsVisible={false}>
      <RecipeWorkspaceHeader
        recipeCode="RCP01"
        versionNumber={1}
        status="APPROVED"
        live={false}
        notLiveReason={null}
        versions={versions}
        selectedVersionId="v1"
        onSelectVersion={vi.fn()}
        canApprove
        selfApproval={false}
        busy={false}
        jsonOpen={false}
        onJsonToggle={vi.fn()}
        showDraftActions={false}
        showLiveActions
        onGoLive={vi.fn()}
        onDisarm={vi.fn()}
        onArchive={vi.fn()}
        canWrite
        {...props}
      />
    </HelpModeProvider>,
  );
}

describe("SF-M6R RecipeWorkspaceHeader", () => {
  it("shows Go Live when disarmed", () => {
    renderHeader({ live: false });
    expect(screen.getByTestId("recipe-go-live")).toHaveTextContent("Go Live");
    expect(screen.queryByTestId("recipe-disarm")).not.toBeInTheDocument();
  });

  it("shows Disarm when live and opens confirm dialog", async () => {
    const user = userEvent.setup();
    renderHeader({ live: true });
    expect(screen.getByTestId("recipe-disarm")).toHaveTextContent("Disarm");
    await user.click(screen.getByTestId("recipe-disarm"));
    expect(screen.getByText(/Take recipe offline/i)).toBeInTheDocument();
  });

  it("hides Go Live when user cannot write", () => {
    renderHeader({ canWrite: false });
    expect(screen.queryByTestId("recipe-go-live")).not.toBeInTheDocument();
  });

  it("puts Archive in overflow not beside Go Live", () => {
    renderHeader();
    expect(screen.getByTestId("recipe-go-live")).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: /Archive version/i })).not.toBeInTheDocument();
    expect(screen.getByTestId("recipe-overflow-trigger")).toBeInTheDocument();
  });

  it("toggles JSON from header control", async () => {
    const user = userEvent.setup();
    const onJson = vi.fn();
    renderHeader({ onJsonToggle: onJson });
    await user.click(screen.getByTestId("recipe-json-toggle"));
    expect(onJson).toHaveBeenCalled();
  });

  it("shows (i) on JSON and Disarm when definitions mode is on", () => {
    render(
      <HelpModeProvider defaultDefinitionsVisible>
        <RecipeWorkspaceHeader
          recipeCode="RCP01"
          versionNumber={1}
          status="APPROVED"
          live
          notLiveReason={null}
          versions={versions}
          selectedVersionId="v1"
          onSelectVersion={vi.fn()}
          canWrite
          canApprove
          selfApproval={false}
          busy={false}
          jsonOpen={false}
          onJsonToggle={vi.fn()}
          showDraftActions={false}
          showLiveActions
          onDisarm={vi.fn()}
        />
      </HelpModeProvider>,
    );
    expect(screen.getByRole("button", { name: /Help for JSON preview/i })).toBeInTheDocument();
    expect(screen.getByRole("button", { name: /Help for Disarm/i })).toBeInTheDocument();
  });
});