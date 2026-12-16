"use client";

import { Button } from "@/components/ui/button";

export function HmiContextMenu({
  open,
  x,
  y,
  disabled,
  onClose,
  onDuplicate,
  onCut,
  onCopy,
  onPaste,
  onDelete,
}: {
  open: boolean;
  x: number;
  y: number;
  disabled: boolean;
  onClose: () => void;
  onDuplicate: () => void;
  onCut: () => void;
  onCopy: () => void;
  onPaste: () => void;
  onDelete: () => void;
}) {
  if (!open || disabled) return null;
  return (
    <div
      className="fixed z-50 min-w-36 rounded-md border border-border bg-card p-1 shadow-[inset_0_1px_0_0_rgba(255,255,255,0.06)]"
      style={{ left: x, top: y }}
      role="menu"
      onMouseLeave={onClose}
    >
      {(
        [
          ["Duplicate", onDuplicate],
          ["Cut", onCut],
          ["Copy", onCopy],
          ["Paste", onPaste],
          ["Delete", onDelete],
        ] as const
      ).map(([label, action]) => (
        <Button
          key={label}
          type="button"
          variant="ghost"
          size="sm"
          className="w-full justify-start"
          onClick={() => {
            action();
            onClose();
          }}
        >
          {label}
        </Button>
      ))}
    </div>
  );
}