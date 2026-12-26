"use client";

import type { CSSProperties } from "react";
import { useEffect, useRef, useState } from "react";
import { cn } from "@/lib/utils";

const MAX_LABEL = 128;

export function HmiCanvasLabelInput({
  value,
  className,
  style,
  onCommit,
  onCancel,
}: {
  value: string;
  className?: string;
  style?: CSSProperties;
  onCommit: (next: string) => void;
  onCancel: () => void;
}) {
  const [draft, setDraft] = useState(value);
  const doneRef = useRef(false);
  const inputRef = useRef<HTMLInputElement>(null);

  useEffect(() => {
    inputRef.current?.focus();
    inputRef.current?.select();
  }, []);

  const finish = (commit: boolean) => {
    if (doneRef.current) return;
    doneRef.current = true;
    if (!commit) {
      onCancel();
      return;
    }
    const next = draft.trim();
    const illegal =
      !next || next.length > MAX_LABEL || next.includes("<") || next.includes(">");
    if (illegal || next === value) onCancel();
    else onCommit(next);
  };

  return (
    <input
      ref={inputRef}
      aria-label="Canvas label"
      maxLength={MAX_LABEL}
      value={draft}
      className={cn(
        "h-full w-full border border-border-emphasis bg-card px-1 text-center text-foreground outline-none",
        className,
      )}
      style={style}
      onChange={(e) => setDraft(e.target.value)}
      onPointerDown={(e) => e.stopPropagation()}
      onClick={(e) => e.stopPropagation()}
      onDoubleClick={(e) => e.stopPropagation()}
      onKeyDown={(e) => {
        e.stopPropagation();
        if (e.key === "Enter") {
          e.preventDefault();
          finish(true);
        } else if (e.key === "Escape") {
          e.preventDefault();
          finish(false);
        }
      }}
      onBlur={() => finish(true)}
    />
  );
}
