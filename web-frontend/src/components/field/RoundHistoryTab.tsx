"use client";

import { useCallback, useEffect, useState } from "react";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { LogbookCorrectionRequestModal } from "@/components/logbook/LogbookCorrectionRequestModal";
import { LogbookUnregisteredBadge } from "@/components/logbook/LogbookUnregisteredBadge";
import { useAuth } from "@/components/AuthProvider";
import { canRequestLogbookCorrection } from "@/lib/authPolicy";
import { fetchReadingHistory } from "@/lib/logbookApi";
import { EvidenceReviewLine } from "@/components/logbook/EvidenceReviewLine";
import type { CorrectionModalReading, ReadingHistoryItem } from "@/lib/logbookTypes";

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
  const { state } = useAuth();
  const role = state.status === "authenticated" ? state.user.role : null;
  const actorId = state.status === "authenticated" ? state.user.actorId : null;
  const canRequest = canRequestLogbookCorrection(role);
  const [items, setItems] = useState<ReadingHistoryItem[]>([]);
  const [error, setError] = useState<string | null>(null);
  const [corrReading, setCorrReading] = useState<CorrectionModalReading | null>(null);

  const reload = useCallback(() => {
    const controller = new AbortController();
    void fetchReadingHistory({ qrToken, page: 0, size: 50 }, controller.signal)
      .then((page) => setItems(page.items))
      .catch((err) => setError(err instanceof Error ? err.message : "Failed to load history"));
    return () => controller.abort();
  }, [qrToken]);

  useEffect(() => reload(), [reload]);

  const canRequestRow = (row: ReadingHistoryItem) =>
    canRequest &&
    row.correctionRequestStatus !== "PENDING" &&
    (role !== "OPERATOR" || row.recordedBy === actorId);

  if (error) {
    return <p className="text-sm text-rose-300">{error}</p>;
  }

  return (
    <>
      <ul className="flex flex-col gap-3">
        {items.length === 0 ? (
          <li className="text-sm text-zinc-400">No readings in this window.</li>
        ) : null}
        {items.map((row) => (
          <li key={row.id} className="rounded-md border border-zinc-800 bg-zinc-900 p-3">
            <div className="flex flex-wrap items-center justify-between gap-2">
              <span className="font-medium text-zinc-100">{row.parameterName}</span>
              {row.unregistered ? <LogbookUnregisteredBadge /> : null}
              {correctionBadge(row.correctionRequestStatus)}
            </div>
            <p className="mt-1 font-mono text-lg text-cyan-400">
              {row.valueText}
              {row.unit ? ` ${row.unit}` : ""}
            </p>
            <p className="text-xs text-zinc-500">{new Date(row.recordedAt).toLocaleString()}</p>
            {row.hasEvidence && row.evidenceUrl ? (
              <div className="mt-2 flex flex-col gap-1">
                {/* eslint-disable-next-line @next/next/no-img-element */}
                <img
                  src={row.evidenceUrl}
                  alt=""
                  className="max-h-28 w-full border border-border object-contain"
                />
                <EvidenceReviewLine review={row.evidenceReview} />
              </div>
            ) : null}
            {canRequestRow(row) ? (
              <Button
                type="button"
                variant="secondary"
                size="sm"
                className="mt-3 min-h-10 w-full border-zinc-700"
                onClick={() =>
                  setCorrReading({
                    readingId: row.id,
                    equipmentBusinessId: row.equipmentBusinessId,
                    parameterName: row.parameterName,
                    valueText: row.valueText,
                    unit: row.unit,
                  })
                }
              >
                Request correction
              </Button>
            ) : null}
            {canRequest && row.correctionRequestStatus === "PENDING" ? (
              <Button
                type="button"
                variant="secondary"
                size="sm"
                disabled
                className="mt-3 min-h-10 w-full border-zinc-700"
              >
                Request pending
              </Button>
            ) : null}
          </li>
        ))}
      </ul>
      <LogbookCorrectionRequestModal
        open={Boolean(corrReading)}
        onOpenChange={(open) => {
          if (!open) setCorrReading(null);
        }}
        reading={corrReading}
        fieldTheme
        onSubmitted={() => {
          reload();
        }}
      />
    </>
  );
}