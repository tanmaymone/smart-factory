// @vitest-environment jsdom
import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { afterEach, describe, expect, it, vi } from "vitest";
import { InfoDisclosure } from "@/components/help/InfoDisclosure";
import { renderWithHelpMode } from "@/components/help/helpTestRender";
import { LabelWithInfo } from "@/components/help/LabelWithInfo";
import { WriteCommandModal } from "@/components/WriteCommandModal";
import { helpTestTelemetryRow } from "@/components/help/helpTestFixtures";
import Link from "next/link";

vi.mock("@/components/AuthProvider", () => ({
  useAuth: () => ({
    state: { status: "authenticated", user: { actorId: "op@x", displayName: "Op", role: "OPERATOR" } },
  }),
}));

vi.mock("@/lib/commands", () => ({
  submitCommand: vi.fn(),
}));

const row = helpTestTelemetryRow({ deadband: 0.1 });

afterEach(() => {
  cleanup();
  vi.clearAllMocks();
});

describe("SF-HELP InfoDisclosureInteraction", () => {
  it("clicking info inside a form does not submit", async () => {
    const user = userEvent.setup();
    const onSubmit = vi.fn((e: SubmitEvent) => e.preventDefault());
    renderWithHelpMode(
      <form
        onSubmit={(e) => {
          onSubmit(e.nativeEvent);
          e.preventDefault();
        }}
      >
        <InfoDisclosure termId="live.column.deadband" />
        <button type="submit">Submit form</button>
      </form>,
    );
    await user.click(screen.getByRole("button", { name: /About Deadband/i }));
    expect(onSubmit).not.toHaveBeenCalled();
  });

  it("clicking info beside checkbox does not toggle checkbox", async () => {
    const user = userEvent.setup();
    renderWithHelpMode(
      <div className="flex items-center gap-2">
        <input type="checkbox" id="c" aria-label="Confirm" />
        <LabelWithInfo termId="write.confirm-interlock" htmlFor="c">
          Confirm text
        </LabelWithInfo>
      </div>,
    );
    const box = screen.getByRole("checkbox", { name: "Confirm" });
    expect(box).not.toBeChecked();
    await user.click(screen.getByRole("button", { name: /About PLC interlocks/i }));
    expect(box).not.toBeChecked();
  });

  it("clicking info in table header does not fire parent header handler", async () => {
    const user = userEvent.setup();
    const onHeaderClick = vi.fn();
    renderWithHelpMode(
      <table>
        <thead>
          <tr>
            <th onClick={onHeaderClick}>
              <span className="inline-flex items-center gap-1">
                <span>Deadband</span>
                <InfoDisclosure termId="live.column.deadband" />
              </span>
            </th>
          </tr>
        </thead>
      </table>,
    );
    await user.click(screen.getByRole("button", { name: /About Deadband/i }));
    expect(onHeaderClick).not.toHaveBeenCalled();
  });

  it("WriteCommandModal info does not submit and Escape closes help only", async () => {
    const user = userEvent.setup();
    const { submitCommand } = await import("@/lib/commands");
    renderWithHelpMode(
      <WriteCommandModal
        open
        row={row}
        siteId="S"
        lineId="L"
        liveRow={row}
        lastCommandEvent={null}
        onOpenChange={() => {}}
      />,
    );
    await user.click(screen.getByRole("button", { name: /About Logbook reason/i }));
    expect(submitCommand).not.toHaveBeenCalled();
    expect(screen.getByRole("dialog", { name: /Governed write/i })).toBeInTheDocument();
    await user.keyboard("{Escape}");
    await waitFor(() => {
      expect(screen.queryByText("How to use")).not.toBeInTheDocument();
    });
    expect(screen.getByRole("dialog", { name: /Governed write/i })).toBeInTheDocument();
  });

  it("pointerdown on info does not propagate to canvas parent", () => {
    const onCanvasPointer = vi.fn();
    renderWithHelpMode(
      <div onPointerDown={onCanvasPointer}>
        <InfoDisclosure termId="live.column.deadband" />
      </div>,
    );
    fireEvent.pointerDown(screen.getByRole("button", { name: /About Deadband/i }));
    expect(onCanvasPointer).not.toHaveBeenCalled();
  });

  it("LabelWithInfo keeps button outside label element", async () => {
    const user = userEvent.setup();
    renderWithHelpMode(
      <LabelWithInfo termId="write.logbook-reason" htmlFor="reason">
        Logbook reason
      </LabelWithInfo>,
    );
    const label = screen.getByText("Logbook reason");
    expect(label.tagName).toBe("LABEL");
    const info = screen.getByRole("button", { name: /About Logbook reason/i });
    expect(label.contains(info)).toBe(false);
    await user.click(info);
    expect(screen.getByText("How to use")).toBeInTheDocument();
  });

  it("sibling nav link is not clicked when info is used", async () => {
    const user = userEvent.setup();
    const onNav = vi.fn((e: { preventDefault: () => void }) => e.preventDefault());
    renderWithHelpMode(
      <div className="flex items-center justify-between gap-1">
        <Link href="/audit" onClick={onNav} className="flex-1">
          Audit
        </Link>
        <InfoDisclosure termId="shell.nav.audit" />
      </div>,
    );
    const info = screen.getByRole("button", { name: /About Audit Logbook/i });
    const link = screen.getByRole("link", { name: "Audit" });
    expect(link.contains(info)).toBe(false);
    await user.click(info);
    expect(onNav).not.toHaveBeenCalled();
  });
});