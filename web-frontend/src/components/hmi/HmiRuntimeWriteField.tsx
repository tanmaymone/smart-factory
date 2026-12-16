"use client";

import { useCallback, useEffect, useRef, useState } from "react";
import {
  isTargetReady,
  resolveTargetValue,
  targetDraftFromValue,
  type TargetDraft,
} from "@/lib/targetValue";
import type { HmiElement } from "@/lib/hmiTypes";
import type { TelemetryRow } from "@/lib/types";
import { cn } from "@/lib/utils";

function valuesEqual(dataType: TelemetryRow["dataType"], a: unknown, b: unknown): boolean {
  if (a === b) return true;
  if (dataType === "BOOLEAN") {
    return Boolean(a) === Boolean(b);
  }
  if (dataType === "STRING") {
    return String(a ?? "") === String(b ?? "");
  }
  const na = Number(a);
  const nb = Number(b);
  if (!Number.isFinite(na) || !Number.isFinite(nb)) {
    return String(a ?? "") === String(b ?? "");
  }
  return na === nb;
}

export function HmiRuntimeWriteField({
  el,
  row,
  editable,
  commitBlocked,
  onRequestConfirm,
}: {
  el: HmiElement & { type: "WRITE_FIELD" };
  row: TelemetryRow;
  editable: boolean;
  commitBlocked: boolean;
  onRequestConfirm: (payload: {
    row: TelemetryRow;
    draft: TargetDraft;
    previousValue: unknown;
    revert: () => void;
  }) => void;
}) {
  const [draft, setDraft] = useState<TargetDraft>(() =>
    targetDraftFromValue(row.dataType, row.value),
  );
  const focusedRef = useRef(false);
  const rowValueRef = useRef(row.value);

  const syncFromRow = useCallback(() => {
    setDraft(targetDraftFromValue(row.dataType, row.value));
  }, [row.dataType, row.value]);

  useEffect(() => {
    if (focusedRef.current) return;
    if (row.value !== rowValueRef.current) {
      rowValueRef.current = row.value;
      syncFromRow();
    }
  }, [row.value, syncFromRow]);

  const tryCommit = () => {
    if (!editable || commitBlocked) {
      syncFromRow();
      return;
    }
    if (!isTargetReady(draft)) {
      syncFromRow();
      return;
    }
    const target = resolveTargetValue(draft);
    if (valuesEqual(row.dataType, target, row.value)) {
      return;
    }
    const previousValue = row.value;
    onRequestConfirm({
      row,
      draft,
      previousValue,
      revert: syncFromRow,
    });
  };

  if (!editable) {
    return null;
  }

  if (draft.kind === "BOOLEAN") {
    const selectValue =
      draft.value === true ? "true" : draft.value === false ? "false" : "";
    return (
      <select
        data-testid="hmi-write-field-input"
        className={cn(
          "mono h-full min-h-0 w-full border-0 bg-transparent px-1 font-mono text-sm tabular-nums text-cyan-400 outline-none",
        )}
        value={selectValue}
        onPointerDown={(e) => e.stopPropagation()}
        onFocus={() => {
          focusedRef.current = true;
        }}
        onBlur={() => {
          focusedRef.current = false;
          tryCommit();
        }}
        onChange={(e) => {
          const v = e.target.value;
          if (v !== "true" && v !== "false") return;
          setDraft({ kind: "BOOLEAN", value: v === "true" });
        }}
      >
        <option value="" disabled>
          —
        </option>
        <option value="true">true</option>
        <option value="false">false</option>
      </select>
    );
  }

  return (
    <input
      data-testid="hmi-write-field-input"
      type={draft.kind === "STRING" ? "text" : "text"}
      inputMode={draft.kind === "STRING" ? "text" : "decimal"}
      className={cn(
        "mono h-full min-h-0 w-full border-0 bg-transparent px-1 text-center font-mono text-sm tabular-nums slashed-zero text-cyan-400 outline-none",
      )}
      value={draft.text}
      onPointerDown={(e) => e.stopPropagation()}
      onFocus={() => {
        focusedRef.current = true;
      }}
      onBlur={() => {
        focusedRef.current = false;
        tryCommit();
      }}
      onKeyDown={(e) => {
        if (e.key === "Escape") {
          e.preventDefault();
          syncFromRow();
          (e.target as HTMLInputElement).blur();
          return;
        }
        if (e.key === "Enter") {
          e.preventDefault();
          tryCommit();
          (e.target as HTMLInputElement).blur();
        }
      }}
      onChange={(e) => {
        if (draft.kind === "STRING") {
          setDraft({ kind: "STRING", text: e.target.value });
        } else {
          setDraft({ kind: draft.kind, text: e.target.value });
        }
      }}
      aria-label={`Write ${el.tagCode}`}
    />
  );
}