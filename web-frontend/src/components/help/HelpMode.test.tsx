// @vitest-environment jsdom
import { cleanup, render, screen } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { afterEach, describe, expect, it } from "vitest";
import { HelpModeProvider } from "@/components/help/HelpModeProvider";
import { HelpModeToggle } from "@/components/help/HelpModeToggle";
import { InfoDisclosure } from "@/components/help/InfoDisclosure";

afterEach(() => {
  cleanup();
  try {
    localStorage.clear();
  } catch {
    /* jsdom without storage */
  }
  delete document.documentElement.dataset.sfHelpDefinitions;
});

describe("SF-HELP Help Mode", () => {
  it("toggle shows and hides low-risk info icons", async () => {
    const user = userEvent.setup();
    render(
      <HelpModeProvider defaultDefinitionsVisible={false}>
        <HelpModeToggle />
        <InfoDisclosure termId="live.column.deadband" />
      </HelpModeProvider>,
    );
    expect(screen.queryByRole("button", { name: /About Deadband/i })).not.toBeInTheDocument();
    await user.click(screen.getByRole("button", { name: /Show field definitions/i }));
    expect(screen.getByRole("button", { name: /About Deadband/i })).toBeInTheDocument();
    await user.click(screen.getByRole("button", { name: /Hide field definitions/i }));
    expect(screen.queryByRole("button", { name: /About Deadband/i })).not.toBeInTheDocument();
  });

  it("? keyboard shortcut toggles definitions when focus is not in an input", async () => {
    const user = userEvent.setup();
    render(
      <HelpModeProvider defaultDefinitionsVisible={false}>
        <InfoDisclosure termId="live.column.deadband" />
        <input aria-label="Test input" />
      </HelpModeProvider>,
    );
    expect(screen.queryByRole("button", { name: /About Deadband/i })).not.toBeInTheDocument();
    await user.keyboard("?");
    expect(screen.getByRole("button", { name: /About Deadband/i })).toBeInTheDocument();
    const input = screen.getByRole("textbox", { name: /Test input/i });
    await user.click(input);
    await user.keyboard("?");
    expect(screen.getByRole("button", { name: /About Deadband/i })).toBeInTheDocument();
  });
});