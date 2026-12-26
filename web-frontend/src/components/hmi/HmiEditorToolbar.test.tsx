// @vitest-environment jsdom
import { cleanup, render, screen } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { afterEach, describe, expect, it, vi } from "vitest";
import { HmiEditorToolbar } from "@/components/hmi/HmiEditorToolbar";

const baseProps = {
  disabled: false,
  selectedCount: 0,
  gridEnabled: true,
  gridSpacing: 8,
  onGridEnabled: vi.fn(),
  onGridSpacing: vi.fn(),
  canvasWidth: 1280,
  canvasHeight: 720,
  onCanvasSize: vi.fn(),
  onUndo: vi.fn(),
  onRedo: vi.fn(),
  canUndo: false,
  canRedo: false,
  onZoomIn: vi.fn(),
  onZoomOut: vi.fn(),
  onZoomFit: vi.fn(),
  onAlign: vi.fn(),
  onDistribute: vi.fn(),
  onMatch: vi.fn(),
  onZ: vi.fn(),
  onGroup: vi.fn(),
  onUngroup: vi.fn(),
  canGroup: false,
  canUngroup: false,
};

afterEach(() => cleanup());

describe("HmiEditorToolbar layout hints", () => {
  it("shows guidance when align is used without enough widgets", async () => {
    const user = userEvent.setup();
    render(<HmiEditorToolbar {...baseProps} selectedCount={1} />);
    await user.click(screen.getByRole("button", { name: "left" }));
    expect(screen.getByTestId("hmi-layout-toolbar-hint")).toHaveTextContent(/left edges/i);
    expect(baseProps.onAlign).not.toHaveBeenCalled();
  });

  it("runs align when two widgets are selected", async () => {
    const user = userEvent.setup();
    const onAlign = vi.fn();
    render(<HmiEditorToolbar {...baseProps} selectedCount={2} onAlign={onAlign} />);
    await user.click(screen.getByRole("button", { name: "center" }));
    expect(screen.queryByTestId("hmi-layout-toolbar-hint")).not.toBeInTheDocument();
    expect(onAlign).toHaveBeenCalledWith("center");
  });
});