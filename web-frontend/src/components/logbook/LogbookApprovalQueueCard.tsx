"use client";

import { useState } from "react";
import { Badge } from "@/components/ui/badge";
import { CommandButtonWithInfo } from "@/components/help/CommandButtonWithInfo";
import { Button } from "@/components/ui/button";
import { approveCorrectionRequest, rejectCorrectionRequest } from "@/lib/logbookApi";
import { EvidenceReviewLine } from "@/components/logbook/EvidenceReviewLine";
import { LogbookUnregisteredBadge } from "@/components/logbook/LogbookUnregisteredBadge";
import type { CorrectionRequestItem } from "@/lib/logbookTypes";

type ReviewError = { code?: string; message?: string };

type Props = {
  row: CorrectionRequestItem;
  currentActorId: string;
  onReviewed: () => void;
};

export function LogbookApprovalQueueCard({ row, currentActorId, onReviewed }: Props) {
  const [note, setNote] = useState("");
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);
  const selfReview = row.requestedBy === currentActorId;
  const pending = row.status === "PENDING";

  const runReview = async (action: "approve" | "reject") => {
    setBusy(true);
    setError(null);
    try {
      const call = action === "approve" ? approveCorrectionRequest : rejectCorrectionRequest;
      await call(row.id, { reviewNote: note.trim() || null });
      onReviewed();
    } catch (err) {
      const e = err as ReviewError;
      setError(e.message ?? "Review failed");
    } finally {
      setBusy(false);
    }
  };

  const prior = row.priorValueText ?? "—";
  const after =
    row.action === "DELETE" ? "(delete reading)" : (row.proposedValueText ?? row.newValueText ?? "—");

  return (
    <li className="rounded-md border border-border bg-card p-4">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <span className="font-display text-sm uppercase tracking-wide">
          {row.equipmentBusinessId ?? "—"} · {row.parameterName ?? "—"}
        </span>
        {row.unregistered ? <LogbookUnregisteredBadge /> : null}
        <Badge variant={row.status === "PENDING" ? "amber" : row.status === "APPROVED" ? "emerald" : "slate"}>
          {row.status}
        </Badge>
      </div>
      <div className="mt-3 grid gap-3 sm:grid-cols-2">
        <div className="rounded-md border border-border bg-background p-3">
          <p className="text-compact text-muted-foreground">Before</p>
          <p className="font-mono text-lg tabular-nums slashed-zero text-foreground">{prior}</p>
        </div>
        <div className="rounded-md border border-border bg-background p-3">
          <p className="text-compact text-muted-foreground">After</p>
          <p className="font-mono text-lg tabular-nums slashed-zero text-cyan-400">{after}</p>
        </div>
      </div>
      {row.action === "DELETE" ? (
        <p className="mt-3 rounded-md border border-rose-500/40 bg-rose-500/10 px-3 py-2 text-sm text-rose-200">
          Approving delete removes the live reading but keeps the correction snapshot and MinIO photo in audit
          history.
        </p>
      ) : null}
      <p className="mt-2 text-sm text-muted-foreground">Reason: {row.reason}</p>
      <p className="font-mono text-xs text-muted-foreground">Requested by {row.requestedBy}</p>
      {row.evidenceUrl ? (
        <div className="mt-2 flex flex-col gap-1">
          {/* eslint-disable-next-line @next/next/no-img-element */}
          <img src={row.evidenceUrl} alt="Evidence" className="max-h-36 rounded border border-border object-contain" />
          <EvidenceReviewLine review={row.evidenceReview} />
        </div>
      ) : null}
      {pending ? (
        <>
          <label className="mt-3 flex flex-col gap-1 text-sm text-muted-foreground">
            Review note
            <textarea
              className="min-h-16 rounded-md border border-border bg-background px-2 py-2 text-foreground"
              value={note}
              onChange={(e) => setNote(e.target.value)}
            />
          </label>
          {selfReview ? (
            <p className="mt-2 text-sm text-amber-300">You requested this correction; another admin must review.</p>
          ) : null}
          {error ? <p className="mt-2 text-sm text-rose-300">{error}</p> : null}
          <div className="mt-3 flex gap-2">
            <CommandButtonWithInfo termId="logbook.approve-correction" showDisclosure={false}>
              <Button size="sm" disabled={busy || selfReview} onClick={() => void runReview("approve")}>
                Approve
              </Button>
            </CommandButtonWithInfo>
            <CommandButtonWithInfo termId="logbook.reject-correction" showDisclosure={false}>
              <Button
                size="sm"
                variant="secondary"
                disabled={busy || selfReview}
                onClick={() => void runReview("reject")}
              >
                Reject
              </Button>
            </CommandButtonWithInfo>
          </div>
        </>
      ) : null}
    </li>
  );
}