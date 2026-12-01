"use client";

import { useEffect, useState } from "react";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { fetchReadingHistory } from "@/lib/logbookApi";
import type { ReadingHistoryItem } from "@/lib/logbookTypes";

function correctionBadge(status: ReadingHistoryItem["correctionRequestStatus"]) {
  if (!status) return null;
  const variant = status === "PENDING" ? "amber" : status === "APPROVED" ? "emerald" : "slate";
  return (
    <Badge variant={variant} className="text-compact uppercase">
      {status}
    </Badge>
  );
}

export function RoundHistoryTab({ qrToken }: { qrToken: string }) {
  const [items, setItems] = useState<ReadingHistoryItem[]>([]);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    const controller = new AbortController();
    void fetchReadingHistory({ qrToken, page: 0, size: 50 }, controller.signal)
      .then((page) => setItems(page.items))
      .catch((err) => setError(err instanceof Error ? err.message : "Failed to load history"));
    return () => controller.abort();
  }, [qrToken]);

  if (error) {
    return <p className="text-sm text-rose-300">{error}</p>;
  }

  return (
    <ul className="flex flex-col gap-3">
      {items.length === 0 ? (
        <li className="text-sm text-zinc-400">No readings in this window.</li>
      ) : null}
      {items.map((row) => (
        <li key={row.id} className="rounded-md border border-zinc-800 bg-zinc-900 p-3">
          <div className="flex flex-wrap items-center justify-between gap-2">
            <span className="font-medium text-zinc-100">{row.parameterName}</span>
            {correctionBadge(row.correctionRequestStatus)}
          </div>
          <p className="mt-1 font-mono text-lg text-cyan-400">
            {row.valueText}
            {row.unit ? ` ${row.unit}` : ""}
          </p>
          <p className="text-xs text-zinc-500">{new Date(row.recordedAt).toLocaleString()}</p>
          {row.hasEvidence ? (
            <a
              href={`/api/logbook/readings/${row.id}/evidence`}
              className="mt-2 inline-block text-xs text-amber-400 underline"
            >
              View evidence
            </a>
          ) : null}
          <Button
            type="button"
            variant="secondary"
            size="sm"
            disabled
            title="Correction requests ship in Step M5.6"
            className="mt-3 min-h-10 w-full border-zinc-700"
          >
            Request correction
          </Button>
        </li>
      ))}
    </ul>
  );
}