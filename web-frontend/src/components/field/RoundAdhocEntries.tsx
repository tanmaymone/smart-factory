"use client";

import { useId, useState } from "react";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import type { ReadingEntryInput } from "@/lib/logbookTypes";

export type AdhocRow = {
  clientKey: string;
  adhocName: string;
  adhocUnit: string;
  valueText: string;
};

export function emptyAdhocRow(clientKey: string): AdhocRow {
  return { clientKey, adhocName: "", adhocUnit: "", valueText: "" };
}

export function adhocRowsToEntries(rows: AdhocRow[]): ReadingEntryInput[] {
  return rows
    .filter((r) => r.adhocName.trim().length > 0 && r.valueText.trim().length > 0)
    .map((r) => ({
      adhocName: r.adhocName.trim(),
      adhocUnit: r.adhocUnit.trim() === "" ? undefined : r.adhocUnit.trim(),
      valueText: r.valueText.trim(),
    }));
}

export function RoundAdhocEntries({
  rows,
  onChange,
}: {
  rows: AdhocRow[];
  onChange: (rows: AdhocRow[]) => void;
}) {
  const baseId = useId();

  const update = (key: string, patch: Partial<AdhocRow>) => {
    onChange(rows.map((r) => (r.clientKey === key ? { ...r, ...patch } : r)));
  };

  const addRow = () => {
    onChange([...rows, emptyAdhocRow(`${baseId}-${rows.length + 1}`)]);
  };

  const removeRow = (key: string) => {
    onChange(rows.filter((r) => r.clientKey !== key));
  };

  return (
    <div className="flex flex-col gap-3 rounded-md border border-dashed border-zinc-700 p-3">
      <div className="flex items-center justify-between gap-2">
        <span className="text-sm font-medium text-zinc-300">Additional parameters (not in catalog)</span>
        <Button type="button" size="sm" variant="secondary" onClick={addRow}>
          Add parameter
        </Button>
      </div>
      {rows.length === 0 ? (
        <p className="text-xs text-zinc-500">Add a name and value for readings not defined in the catalog.</p>
      ) : null}
      {rows.map((row) => (
        <div key={row.clientKey} className="flex flex-col gap-2 border-t border-zinc-800 pt-2 first:border-t-0 first:pt-0">
          <div className="flex flex-wrap gap-2">
            <label className="flex min-w-[10rem] flex-1 flex-col gap-1">
              <span className="text-xs text-zinc-400">Name</span>
              <Input
                className="min-h-11 border-zinc-700 bg-zinc-900"
                value={row.adhocName}
                onChange={(e) => update(row.clientKey, { adhocName: e.target.value })}
              />
            </label>
            <label className="flex w-28 flex-col gap-1">
              <span className="text-xs text-zinc-400">Unit (optional)</span>
              <Input
                className="min-h-11 border-zinc-700 bg-zinc-900"
                value={row.adhocUnit}
                onChange={(e) => update(row.clientKey, { adhocUnit: e.target.value })}
              />
            </label>
          </div>
          <label className="flex flex-col gap-1">
            <span className="text-xs text-zinc-400">Value</span>
            <Input
              className="min-h-11 border-zinc-700 bg-zinc-900 font-mono text-lg"
              inputMode="decimal"
              value={row.valueText}
              onChange={(e) => update(row.clientKey, { valueText: e.target.value })}
            />
          </label>
          <Button type="button" size="sm" variant="ghost" className="self-start text-zinc-400" onClick={() => removeRow(row.clientKey)}>
            Remove
          </Button>
        </div>
      ))}
    </div>
  );
}