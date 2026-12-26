// @vitest-environment jsdom
import { cleanup, fireEvent, render, screen } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { afterEach, describe, expect, it, vi } from "vitest";
import { HmiEditorViewport } from "@/components/hmi/HmiEditorViewport";
import { HmiElementView } from "@/components/hmi/HmiElementView";
import { HmiInspector } from "@/components/hmi/HmiInspector";
import type { HmiElement } from "@/lib/hmiTypes";

afterEach(() => cleanup());

const textBox: HmiElement = {
  type: "STATIC_TEXT_BOX",
  id: "t1",
  x: 0,
  y: 0,
  width: 120,
  height: 28,
  z: 1,
  click: { type: "NONE" },
  rules: [],
  text: "Hello",
};

const ioField: HmiElement = {
  type: "IO_FIELD",
  id: "io",
  x: 0,
  y: 0,
  width: 120,
  height: 32,
  z: 1,
  click: { type: "NONE" },
  rules: [],
  tagCode: "TAG",
  fractionDigits: 1,
  showUnit: false,
};

const writeField: HmiElement = {
  type: "WRITE_FIELD",
  id: "wf",
  x: 0,
  y: 0,
  width: 120,
  height: 32,
  z: 1,
  click: { type: "NONE" },
  rules: [],
  tagCode: "SP-1",
  fractionDigits: 1,
  showUnit: false,
};

const elementViewBaseProps = {
  rowByTag: new Map(),
  tagMeta: new Map(),
  edgeHealth: null,
} as const;

const tags = [
  { tagCode: "FT-1", description: "Flow" },
  { tagCode: "PT-101", description: "Pressure" },
];

describe("SF-M72 canvas label and tag dropdown", () => {
  it("commits a canvas label edit and reverts a blank label", async () => {
    const user = userEvent.setup();
    const onCommit = vi.fn();
    const onCancel = vi.fn();
    const { rerender } = render(
      <HmiElementView
        el={textBox}
        mode="studio"
        rowByTag={new Map()}
        tagMeta={new Map()}
        edgeHealth={null}
        labelEditing
        onCommitLabel={onCommit}
        onCancelLabelEdit={onCancel}
      />,
    );
    const input = screen.getByRole("textbox", { name: "Canvas label" });
    expect(input).toHaveValue("Hello");
    await user.clear(input);
    await user.type(input, "Tank 1");
    fireEvent.blur(input);
    expect(onCommit).toHaveBeenCalledWith("Tank 1");

    rerender(<div />);
    rerender(
      <HmiElementView
        el={textBox}
        mode="studio"
        rowByTag={new Map()}
        tagMeta={new Map()}
        edgeHealth={null}
        labelEditing
        onCommitLabel={onCommit}
        onCancelLabelEdit={onCancel}
      />,
    );
    const again = screen.getByRole("textbox", { name: "Canvas label" });
    await user.clear(again);
    fireEvent.blur(again);
    expect(onCancel).toHaveBeenCalled();
    expect(onCommit).toHaveBeenCalledTimes(1);
  });

  it("starts a label edit on double-click and ignores tags without a label", () => {
    const onBegin = vi.fn();
    render(
      <HmiEditorViewport
        canvasWidth={1280}
        canvasHeight={720}
        elements={[textBox, ioField]}
        hasBackground={false}
        screenId="s"
        versionId="v"
        backgroundRevision={1}
        selectedIds={[]}
        anchorId={null}
        canEdit
        gridEnabled={false}
        gridSpacing={8}
        zoom={1}
        setZoom={() => undefined}
        pan={{ x: 0, y: 0 }}
        setPan={() => undefined}
        onSelect={() => undefined}
        onElementsChange={() => undefined}
        onBeginLabelEdit={onBegin}
        renderElement={(el) => (
          <span>
            {el.type === "STATIC_TEXT_BOX" ? el.text : el.type === "IO_FIELD" ? el.tagCode : el.id}
          </span>
        )}
      />,
    );
    fireEvent.doubleClick(screen.getByText("Hello"));
    fireEvent.doubleClick(screen.getByText("TAG"));
    expect(onBegin).toHaveBeenCalledTimes(1);
    expect(onBegin).toHaveBeenCalledWith("t1");
  });

  it("starts a label edit from a second press on the same widget", () => {
    HTMLElement.prototype.setPointerCapture = () => undefined;
    const onBegin = vi.fn();
    render(
      <HmiEditorViewport
        canvasWidth={1280}
        canvasHeight={720}
        elements={[textBox]}
        hasBackground={false}
        screenId="s"
        versionId="v"
        backgroundRevision={1}
        selectedIds={[]}
        anchorId={null}
        canEdit
        gridEnabled={false}
        gridSpacing={8}
        zoom={1}
        setZoom={() => undefined}
        pan={{ x: 0, y: 0 }}
        setPan={() => undefined}
        onSelect={() => undefined}
        onElementsChange={() => undefined}
        onBeginLabelEdit={onBegin}
        renderElement={(el) => <span>{el.type === "STATIC_TEXT_BOX" ? el.text : el.id}</span>}
      />,
    );
    const label = screen.getByText("Hello");
    fireEvent.pointerDown(label, { button: 0, pointerId: 1 });
    fireEvent.pointerDown(label, { button: 0, pointerId: 1 });
    expect(onBegin).toHaveBeenCalledWith("t1");
  });

  it("removes a dynamization rule in draft edit mode", async () => {
    const user = userEvent.setup();
    const onChange = vi.fn();
    const ruleA = {
      op: "GT" as const,
      tagCode: "TAG",
      value: 1,
      valueTo: null,
      effect: { kind: "VISIBLE" as const, visible: true, color: null },
    };
    const ruleB = {
      op: "LT" as const,
      tagCode: "PT-101",
      value: 0,
      valueTo: null,
      effect: { kind: "BLINK" as const, visible: true, color: null },
    };
    const el: HmiElement = { ...ioField, rules: [ruleA, ruleB] };
    render(<HmiInspector element={el} readOnly={false} screens={[]} tags={tags} onChange={onChange} />);
    await user.click(screen.getByRole("button", { name: "Remove dynamization rule 1" }));
    expect(onChange).toHaveBeenCalledWith(expect.objectContaining({ rules: [ruleB] }));
  });

  it("offers registry tags in a dropdown and keeps an unbound code", async () => {
    const user = userEvent.setup();
    const onChange = vi.fn();
    render(
      <HmiInspector element={ioField} readOnly={false} screens={[]} tags={tags} onChange={onChange} />,
    );
    const select = screen.getByRole("combobox", { name: "tagCode" });
    expect(screen.getByRole("option", { name: "PT-101 — Pressure" })).toBeInTheDocument();
    expect(screen.getByRole("option", { name: "FT-1 — Flow" })).toBeInTheDocument();
    expect(screen.getByRole("option", { name: "TAG" })).toBeInTheDocument();
    await user.selectOptions(select, "PT-101");
    expect(onChange).toHaveBeenCalledWith(expect.objectContaining({ tagCode: "PT-101" }));
  });
});

describe("HMI writable field affordance", () => {
  it("shows a pencil mark on WRITE_FIELD but not IO_FIELD in studio", () => {
    const { rerender } = render(
      <HmiElementView el={ioField} mode="studio" {...elementViewBaseProps} />,
    );
    expect(screen.queryByTestId("hmi-writable-field-mark")).not.toBeInTheDocument();

    rerender(<HmiElementView el={writeField} mode="studio" {...elementViewBaseProps} />);
    expect(screen.getByTestId("hmi-writable-field-mark")).toBeInTheDocument();
  });

  it("shows a pencil mark on runtime WRITE_FIELD only when editable", () => {
    const { rerender } = render(
      <HmiElementView
        el={writeField}
        mode="runtime"
        writeFieldEditable={false}
        {...elementViewBaseProps}
      />,
    );
    expect(screen.queryByTestId("hmi-writable-field-mark")).not.toBeInTheDocument();

    rerender(
      <HmiElementView
        {...elementViewBaseProps}
        el={writeField}
        mode="runtime"
        writeFieldEditable
        onWriteFieldRequestConfirm={vi.fn()}
        rowByTag={
          new Map([
            ["SP-1", { tagCode: "SP-1", value: 10, dataType: "FLOAT", hasSample: true } as never],
          ])
        }
      />,
    );
    expect(screen.getByTestId("hmi-writable-field-mark")).toBeInTheDocument();
  });
});
