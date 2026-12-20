// @vitest-environment jsdom
import { cleanup, render, screen, waitFor, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { afterEach, describe, expect, it, vi } from "vitest";
import { HelpDisclosureCueProvider } from "@/components/help/HelpDisclosureCue";
import { InfoDisclosure } from "@/components/help/InfoDisclosure";
import { HelpModeProvider } from "@/components/help/HelpModeProvider";
import { renderWithHelpMode } from "@/components/help/helpTestRender";

afterEach(() => {
  cleanup();
});

describe("SF-HELP InfoDisclosure", () => {
  it("opens on click and closes on second click", async () => {
    const user = userEvent.setup();
    renderWithHelpMode(<InfoDisclosure termId="live.column.deadband" />);
    const trigger = screen.getByRole("button", { name: /About Deadband/i });
    await user.click(trigger);
    expect(screen.getByText("Meaning")).toBeInTheDocument();
    await user.click(trigger);
    await waitFor(() => {
      expect(screen.queryByText("How to use")).not.toBeInTheDocument();
    });
  });

  it("opening a second disclosure closes the first", async () => {
    const user = userEvent.setup();
    renderWithHelpMode(
      <>
        <InfoDisclosure termId="live.column.deadband" />
        <InfoDisclosure termId="live.column.severity" />
      </>,
    );
    await user.click(screen.getByRole("button", { name: /About Deadband/i }));
    expect(screen.getByText(/Smallest change needed before the plant/i)).toBeInTheDocument();
    await user.click(screen.getByRole("button", { name: /About Severity/i }));
    await waitFor(() => {
      expect(screen.queryByText(/Smallest change needed before the plant/i)).not.toBeInTheDocument();
    });
    expect(screen.getByText(/Alarm state from warning/i)).toBeInTheDocument();
  });

  it("opens on Enter and Space", async () => {
    const user = userEvent.setup();
    renderWithHelpMode(<InfoDisclosure termId="live.column.deadband" />);
    const trigger = screen.getByRole("button", { name: /About Deadband/i });
    trigger.focus();
    await user.keyboard("{Enter}");
    expect(screen.getByText("How to use")).toBeInTheDocument();
    await user.keyboard("{Escape}");
    await waitFor(() => expect(screen.queryByText("How to use")).not.toBeInTheDocument());
    trigger.focus();
    await user.keyboard(" ");
    expect(screen.getByText("How to use")).toBeInTheDocument();
  });

  it("closes on Escape", async () => {
    const user = userEvent.setup();
    renderWithHelpMode(<InfoDisclosure termId="live.column.deadband" />);
    await user.click(screen.getByRole("button", { name: /About Deadband/i }));
    expect(screen.getByText("How to use")).toBeInTheDocument();
    await user.keyboard("{Escape}");
    await waitFor(() => expect(screen.queryByText("How to use")).not.toBeInTheDocument());
  });

  it("closes on outside click", async () => {
    const user = userEvent.setup();
    renderWithHelpMode(
      <div>
        <InfoDisclosure termId="live.column.deadband" />
        <button type="button">Outside</button>
      </div>,
    );
    await user.click(screen.getByRole("button", { name: /About Deadband/i }));
    expect(screen.getByText("How to use")).toBeInTheDocument();
    await user.click(screen.getByRole("button", { name: "Outside" }));
    await waitFor(() => expect(screen.queryByText("How to use")).not.toBeInTheDocument());
  });

  it("exposes Radix aria-expanded and aria-controls", async () => {
    const user = userEvent.setup();
    renderWithHelpMode(<InfoDisclosure termId="live.column.deadband" />);
    const trigger = screen.getByRole("button", { name: /About Deadband/i });
    expect(trigger).toHaveAttribute("aria-expanded", "false");
    await user.click(trigger);
    expect(trigger).toHaveAttribute("aria-expanded", "true");
    const controls = trigger.getAttribute("aria-controls");
    expect(controls).toBeTruthy();
    expect(document.getElementById(controls!)).toBeTruthy();
  });

  it("renders meaning, functionality, and optional safety", async () => {
    const user = userEvent.setup();
    renderWithHelpMode(<InfoDisclosure termId="write.governed-modal" />);
    await user.click(screen.getByRole("button", { name: /About Governed write/i }));
    const panel = screen.getByText("Meaning").closest("div")?.parentElement;
    expect(panel).toBeTruthy();
    expect(screen.getByText("Safety")).toBeInTheDocument();
    expect(screen.queryByText("Example")).not.toBeInTheDocument();
  });

  it("applies console vs field variant classes", () => {
    const { rerender } = renderWithHelpMode(<InfoDisclosure termId="live.column.deadband" />);
    expect(screen.getByRole("button", { name: /About Deadband/i })).toHaveClass("h-6");
    rerender(
      <HelpModeProvider defaultDefinitionsVisible>
        <InfoDisclosure termId="logbook.field.webauthn-stepup" variant="field" />
      </HelpModeProvider>,
    );
    expect(screen.getByRole("button", { name: /About Biometric/i })).toHaveClass("min-h-11");
  });

  it("interpolates site and line labels with defaults", async () => {
    const user = userEvent.setup();
    renderWithHelpMode(
      <InfoDisclosure termId="shell.site-line" labels={{ siteLabel: "Plant", lineLabel: "Area" }} />,
    );
    await user.click(screen.getByRole("button", { name: /About Plant \/ Area/i }));
    expect(screen.getByText(/Plant \/ Area/)).toBeInTheDocument();
    cleanup();
    renderWithHelpMode(<InfoDisclosure termId="shell.site-line" />);
    await user.click(screen.getByRole("button", { name: /About Site \/ Line/i }));
    expect(within(document.body).getByText("Site / Line")).toBeInTheDocument();
  });

  it("hides non–high-risk triggers until Help Mode is on", () => {
    const { unmount } = renderWithHelpMode(<InfoDisclosure termId="live.column.deadband" />, {
      definitionsVisible: false,
    });
    expect(screen.queryByRole("button", { name: /About Deadband/i })).not.toBeInTheDocument();
    unmount();
    renderWithHelpMode(<InfoDisclosure termId="write.governed-modal" />, {
      definitionsVisible: false,
    });
    expect(screen.getByRole("button", { name: /About Governed write/i })).toBeInTheDocument();
  });

  it("merged termIds open a single popover with multiple sections", async () => {
    const user = userEvent.setup();
    renderWithHelpMode(
      <InfoDisclosure termIds={["approvals.maker-checker", "write.pending-approval"]} />,
    );
    await user.click(screen.getByRole("button", { name: /About 2 topics/i }));
    expect(screen.getByText(/Separation between person requesting/i)).toBeInTheDocument();
    expect(screen.getByText(/no PLC write yet/i)).toBeInTheDocument();
  });

  it("avoids cyan resting styles when definitions are on (standard cue)", () => {
    renderWithHelpMode(<InfoDisclosure termId="live.column.deadband" />);
    const trigger = screen.getByRole("button", { name: /About Deadband/i });
    expect(trigger.className).not.toMatch(/cyan/);
    expect(trigger).toHaveClass("opacity-70");
  });

  it("uses muted resting opacity on badge-dense screens", () => {
    renderWithHelpMode(
      <HelpDisclosureCueProvider cue="muted">
        <InfoDisclosure termId="recipes.target-tag" />
      </HelpDisclosureCueProvider>,
    );
    const trigger = screen.getByRole("button", { name: /About Target tag/i });
    expect(trigger).toHaveClass("opacity-40");
    expect(trigger.className).not.toMatch(/cyan/);
  });

  it("trigger is type button and does not open on hover", async () => {
    const user = userEvent.setup();
    renderWithHelpMode(<InfoDisclosure termId="live.column.deadband" />);
    const trigger = screen.getByRole("button", { name: /About Deadband/i });
    expect(trigger).toHaveAttribute("type", "button");
    await user.hover(trigger);
    expect(screen.queryByText("How to use")).not.toBeInTheDocument();
  });
});