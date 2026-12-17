"use client";

import { useCallback, useEffect, useState } from "react";
import { Button } from "@/components/ui/button";
import { EvidenceReviewLine } from "@/components/logbook/EvidenceReviewLine";
import { fetchLogbookAudit } from "@/lib/logbookApi";
import type { LogbookAuditEventItem, LogbookAuditKind } from "@/lib/logbookTypes";

const KINDS: Array<LogbookAuditKind | ""> = [
  "",
  "area",
  "equipment",
  "parameter",
  "assignment",
  "field_credential",
  "correction_requested",
  "correction_approved",
  "correction_rejected",
];

type Props = {
  siteId?: string;
  lineId?: string;
  enabled?: boolean;
};

export function LogbookAuditFeedPanel({ siteId, lineId, enabled = true }: Props) {
  const [kind, setKind] = useState<LogbookAuditKind | "">("");
  const [page, setPage] = useState(0);
  const [items, setItems] = useState<LogbookAuditEventItem[]>([]);
  const [totalPages, setTotalPages] = useState(0);
  const [error, setError] = useState<string | null>(null);
  const [expandedId, setExpandedId] = useState<string | null>(null);

  const load = useCallback(() => {
    if (!enabled) return;
    const controller = new AbortController();
    void fetchLogbookAudit(
      {
        kind: kind || undefined,
        siteId: siteId || undefined,
        lineId: lineId || undefined,
        page,
        size: 25,
      },
      controller.signal,
    )
      .then((res) => {
        setItems(res.items);
        setTotalPages(res.totalPages);
        setError(null);
      })
      .catch((err) => setError(err instanceof Error ? err.message : "Audit load failed"));
    return () => controller.abort();
  }, [enabled, kind, lineId, page, siteId]);

  useEffect(() => load(), [load]);

  useEffect(() => {
    setPage(0);
  }, [kind, siteId, lineId]);

  if (!enabled) return null;

  return (
    <div className="flex flex-col gap-3">
      <label className="flex max-w-sm flex-col gap-1 text-sm text-muted-foreground">
        Kind
        <select
          className="rounded-md border border-border bg-card px-2 py-2 text-foreground"
          value={kind}
          onChange={(e) => setKind(e.target.value as LogbookAuditKind | "")}
        >
          {KINDS.map((k) => (
            <option key={k || "all"} value={k}>
              {k ? k.replace(/_/g, " ") : "All kinds"}
            </option>
          ))}
        </select>
      </label>
      {error ? <p className="text-sm text-rose-300">{error}</p> : null}
      <ul className="flex flex-col gap-2">
        {items.length === 0 ? (
          <li className="text-sm text-muted-foreground">No audit events in this page.</li>
        ) : null}
        {items.map((row) => (
          <li key={row.id} className="rounded-md border border-border bg-card p-3 text-sm">
            <AuditRowHeader row={row} />
            {row.evidenceUrl ? (
              <div className="mt-2 flex flex-col gap-1">
                {/* eslint-disable-next-line @next/next/no-img-element */}
                <img
                  src={row.evidenceUrl}
                  alt=""
                  className="max-h-24 rounded border border-border object-contain"
                />
                <EvidenceReviewLine review={row.evidenceReview} />
              </div>
            ) : null}
            <button
              type="button"
              className="mt-2 text-xs text-muted-foreground underline"
              onClick={() => setExpandedId(expandedId === row.id ? null : row.id)}
            >
              {expandedId === row.id ? "Hide details" : "Show details"}
            </button>
            {expandedId === row.id && row.detailsJson ? (
              <pre className="mt-2 max-h-40 overflow-auto rounded border border-border bg-background p-2 font-mono text-xs">
                {row.detailsJson}
              </pre>
            ) : null}
          </li>
        ))}
      </ul>
      <div className="flex justify-end gap-2">
        <Button variant="secondary" size="sm" disabled={page <= 0} onClick={() => setPage((p) => Math.max(0, p - 1))}>
          Previous
        </Button>
        <Button
          variant="secondary"
          size="sm"
          disabled={page + 1 >= totalPages}
          onClick={() => setPage((p) => p + 1)}
        >
          Next
        </Button>
      </div>
    </div>
  );
}

function AuditRowHeader({ row }: { row: LogbookAuditEventItem }) {
  return (
    <div className="flex flex-wrap items-baseline justify-between gap-2">
      <span className="font-display text-compact uppercase tracking-wide text-foreground">{row.kind}</span>
      <span className="font-mono text-xs tabular-nums text-muted-foreground">
        {new Date(row.occurredAt).toLocaleString()}
      </span>
      <p className="w-full text-foreground">{row.summary}</p>
      <p className="font-mono text-xs text-muted-foreground">{row.actorId}</p>
    </div>
  );
}