// @vitest-environment jsdom
import { cleanup, render, screen } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { afterEach, describe, expect, it } from "vitest";
import { Button } from "@/components/ui/button";
import { CommandButtonWithInfo } from "@/components/help/CommandButtonWithInfo";
import { renderWithHelpMode } from "@/components/help/helpTestRender";

afterEach(() => {
  cleanup();
});

describe("SF-HELP CommandButtonWithInfo", () => {
  it("shows merged help on the command button when definitions are on", async () => {
    const user = userEvent.setup();
    renderWithHelpMode(
      <CommandButtonWithInfo termIds={["write.governed-modal", "write.submit-command"]}>
        <Button type="button">Submit command</Button>
      </CommandButtonWithInfo>,
    );
    const submit = screen.getByRole("button", { name: "Submit command" });
    expect(submit.className).toMatch(/ring-cyan-500/);
    await user.click(screen.getByRole("button", { name: /Help for Submit command/i }));
    expect(screen.getByText(/Governed write/i)).toBeInTheDocument();
  });

  it("shows help icon for compact commands when definitions are on", () => {
    renderWithHelpMode(
      <CommandButtonWithInfo termId="registry.save-tag" showDisclosure={false}>
        <Button type="button">Save</Button>
      </CommandButtonWithInfo>,
      { definitionsVisible: true },
    );
    expect(screen.getByRole("button", { name: /Help for Save/i })).toBeInTheDocument();
  });

  it("high-risk command shows subtle ring without disclosure when definitions are off", () => {
    renderWithHelpMode(
      <CommandButtonWithInfo termId="write.submit-command" showDisclosure={false}>
        <Button type="button">Submit command</Button>
      </CommandButtonWithInfo>,
      { definitionsVisible: false },
    );
    expect(screen.queryByRole("button", { name: /About/i })).not.toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Submit command" }).className).toMatch(/ring-border/);
  });
});