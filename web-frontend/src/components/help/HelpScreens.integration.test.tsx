// @vitest-environment jsdom
import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { afterEach, describe, expect, it, vi } from "vitest";
import { TelemetryTable } from "@/components/TelemetryTable";
import { WriteCommandModal } from "@/components/WriteCommandModal";
import { RegistryTagTable } from "@/components/registry/RegistryTagTable";
import { FieldLogbookLayout } from "@/components/field/FieldLogbookLayout";
import { FieldSignInView } from "@/components/field/FieldSignInView";
import { RoundEquipmentTabs } from "@/components/field/RoundEquipmentTabs";
import { helpTestTelemetryRow } from "@/components/help/helpTestFixtures";
import { InfoDisclosure } from "@/components/help/InfoDisclosure";
import { renderWithHelpMode } from "@/components/help/helpTestRender";

vi.mock("@/components/AuthProvider", () => ({
  useAuth: () => ({
    state: { status: "unauthenticated" },
    signOut: vi.fn(),
    refresh: vi.fn(),
  }),
}));

vi.mock("next/navigation", () => ({
  useRouter: () => ({ replace: vi.fn(), push: vi.fn() }),
  useSearchParams: () => new URLSearchParams(),
  usePathname: () => "/",
}));

vi.mock("@/lib/commands", () => ({
  submitCommand: vi.fn(),
}));

const telemetryRow = helpTestTelemetryRow();

afterEach(() => {
  cleanup();
  sessionStorage.clear();
});

describe("SF-HELP screen integration", () => {
  it("live table shows Deadband and OPC/Freshness header help", async () => {
    const user = userEvent.setup();
    renderWithHelpMode(
      <TelemetryTable
        rows={[telemetryRow]}
        siteLifecycle="ACTIVE"
        lineLifecycle="ACTIVE"
        showWriteColumn={false}
      />,
    );
    await user.click(screen.getByRole("button", { name: /About Deadband/i }));
    expect(screen.getByText(/Smallest change needed before the plant/i)).toBeInTheDocument();
    await user.keyboard("{Escape}");
    await user.click(screen.getByRole("button", { name: /About OPC \/ Freshness/i }));
    expect(screen.getByText(/How to use/i)).toBeInTheDocument();
  });

  it("WriteCommandModal logbook help includes PLC safety; Escape keeps modal", async () => {
    const user = userEvent.setup();
    renderWithHelpMode(
      <WriteCommandModal
        open
        row={telemetryRow}
        siteId="S"
        lineId="L"
        liveRow={telemetryRow}
        lastCommandEvent={null}
        onOpenChange={() => {}}
      />,
    );
    await user.click(screen.getByRole("button", { name: /Help for Submit command/i }));
    expect(screen.getByText(/hardwired plant safety/i)).toBeInTheDocument();
    await user.keyboard("{Escape}");
    await user.click(screen.getByRole("button", { name: /About Logbook reason/i }));
    expect(screen.getByText(/Required note stored permanently/i)).toBeInTheDocument();
    expect(screen.getByRole("checkbox")).toBeInTheDocument();
    await user.keyboard("{Escape}");
    expect(screen.getByRole("dialog", { name: /Governed write/i })).toBeInTheDocument();
  });

  it("registry Tag mappings Deadband and Writable headers expose help", async () => {
    const user = userEvent.setup();
    renderWithHelpMode(<RegistryTagTable tags={[]} />);
    await user.click(screen.getByRole("button", { name: /About Deadband/i }));
    expect(screen.getByText(/How to use/i)).toBeInTheDocument();
    await user.keyboard("{Escape}");
    await user.click(screen.getByRole("button", { name: /About Writable/i }));
    expect(screen.getByText(/Meaning/i)).toBeInTheDocument();
  });

  it("audit Status column help explains command lifecycle", async () => {
    const user = userEvent.setup();
    renderWithHelpMode(<InfoDisclosure termId="audit.status-column" />);
    await user.click(screen.getByRole("button", { name: /About Command status/i }));
    expect(screen.getByText(/Stages of a write/i)).toBeInTheDocument();
  });

  it("approvals maker-checker and pending help opens in one control", async () => {
    const user = userEvent.setup();
    renderWithHelpMode(
      <InfoDisclosure termIds={["approvals.maker-checker", "write.pending-approval"]} />,
    );
    await user.click(screen.getByRole("button", { name: /About 2 topics/i }));
    expect(screen.getByText(/Separation between person requesting/i)).toBeInTheDocument();
    expect(screen.getByText(/no PLC write yet/i)).toBeInTheDocument();
  });

  it("onboarding Security mode help explains OPC UA modes", async () => {
    const user = userEvent.setup();
    renderWithHelpMode(<InfoDisclosure termId="onboarding.security-mode" />);
    await user.click(screen.getByRole("button", { name: /About Security mode/i }));
    expect(screen.getByText(/How strongly the OPC connection/i)).toBeInTheDocument();
  });

  it("logbook Discrepancy help opens", async () => {
    const user = userEvent.setup();
    renderWithHelpMode(<InfoDisclosure termId="logbook.discrepancy" />);
    await user.click(screen.getByRole("button", { name: /About Discrepancy/i }));
    expect(screen.getByText(/manual reading differs from linked live telemetry/i)).toBeInTheDocument();
  });

  it("HMI flow tag help pointerdown does not reach canvas parent", () => {
    const onCanvasPointer = vi.fn();
    renderWithHelpMode(
      <div onPointerDown={onCanvasPointer}>
        <InfoDisclosure termId="hmi.flow-tag" />
      </div>,
    );
    fireEvent.pointerDown(screen.getByRole("button", { name: /About Flow tag/i }));
    expect(onCanvasPointer).not.toHaveBeenCalled();
  });

  it("shift site timezone help opens", async () => {
    const user = userEvent.setup();
    renderWithHelpMode(<InfoDisclosure termId="shift.site-timezone" />);
    await user.click(screen.getByRole("button", { name: /About Site clock/i }));
    expect(screen.getByText(/plant clock from the site record/i)).toBeInTheDocument();
  });

  it("field sign-in uses field variant and no console chrome", () => {
    renderWithHelpMode(<FieldSignInView />);
    expect(screen.getByRole("button", { name: /About Operator sign-in/i })).toHaveClass(
      "min-h-11",
    );
    expect(screen.queryByText("Live Console")).not.toBeInTheDocument();
  });

  it("round scan nav has three tab buttons and QR grant copy outside nav", () => {
    renderWithHelpMode(<RoundEquipmentTabs qrToken="tok" />);
    const nav = screen.getByRole("navigation");
    expect(nav.querySelectorAll("button")).toHaveLength(3);
    expect(screen.getByText(/Scan the equipment QR code/i)).toBeInTheDocument();
    const infoButtons = screen.getAllByRole("button", { name: /About /i });
    for (const btn of infoButtons) {
      expect(nav.contains(btn)).toBe(false);
    }
  });

  it("field layout excludes Live Console chrome", () => {
    renderWithHelpMode(
      <FieldLogbookLayout>
        <p>child</p>
      </FieldLogbookLayout>,
    );
    expect(screen.getByText("Round logbook")).toBeInTheDocument();
    expect(screen.queryByText("Live Console")).not.toBeInTheDocument();
  });
});