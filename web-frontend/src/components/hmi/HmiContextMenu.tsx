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
  onGroup,
  onUngroup,
  canGroup,
  canUngroup,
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
  onGroup: () => void;
  onUngroup: () => void;
  canGroup: boolean;
  canUngroup: boolean;
}) {
  if (!open || disabled) return null;
  return (
    <div
      className="fixed z-[100] min-w-36 rounded-md border border-border bg-card p-1 shadow-[inset_0_1px_0_0_rgba(255,255,255,0.06)]"
      style={{ left: x, top: y }}
      role="menu"
      onMouseLeave={onClose}
    >
      {(
        [
          ["Group", onGroup, !disabled && canGroup],
          ["Ungroup", onUngroup, !disabled && canUngroup],
          ["Duplicate", onDuplicate, !disabled],
          ["Cut", onCut, !disabled],
          ["Copy", onCopy, !disabled],
          ["Paste", onPaste, !disabled],
          ["Delete", onDelete, !disabled],
        ] as const
      ).map(([label, action, enabled]) => (
        <Button
          key={label}
          type="button"
          variant="ghost"
          size="sm"
          className="w-full justify-start"
          disabled={!enabled}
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