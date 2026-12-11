"use client";

import { useEffect, useRef, useState } from "react";
import { WriteCommandModal, type WriteCommandProvenance } from "@/components/WriteCommandModal";
import { Button } from "@/components/ui/button";
import { matchesBatchEventScope } from "@/lib/batchEventScope";
import type { BatchStreamEvent } from "@/lib/batchStreamTypes";
import { listBatchProposals, rejectBatchProposal } from "@/lib/recipeApi";
import type { RecipeCommandProposalResponse } from "@/lib/recipeTypes";
import { subscribeTelemetryStream } from "@/lib/telemetryStreamHub";
import { MvStatusPills } from "@/components/batch/MvStatusPills";
import { resolveEntityLabels, type ResolvedEntityLabels } from "@/lib/entityLabels";
import {
  resolveWriteHandoffRow,
  writeHandoffBlockMessage,
} from "@/lib/writeHandoff";
import type {
  EdgeHealthState,
  LatestTagState,
  RegistryLifecycle,
  TagMapping,
  TelemetryRow,
} from "@/lib/types";
import type { CommandUpdateEvent } from "@/lib/types";

export function PendingProposalsPanel({
  siteId,
  lineId,
  batchId,
  generation,
  entityLabels = resolveEntityLabels(null),
  siteLifecycle,
  lineLifecycle,
  registry,
  liveSamples,
  edgeHealth,
  lastCommandEvent,
  canWrite,
}: {
  siteId: string;
  lineId: string;
  batchId: string;
  generation: number;
  entityLabels?: ResolvedEntityLabels;
  siteLifecycle?: RegistryLifecycle | null;
  lineLifecycle?: RegistryLifecycle | null;
  registry: TagMapping[];
  liveSamples: Record<string, LatestTagState>;
  edgeHealth?: EdgeHealthState | null;
  lastCommandEvent: CommandUpdateEvent | null;
  canWrite: boolean;
}) {
  const [pendingOnly, setPendingOnly] = useState(true);
  const [proposals, setProposals] = useState<RecipeCommandProposalResponse[]>([]);
  const [writeOpen, setWriteOpen] = useState(false);
  const [writeRow, setWriteRow] = useState<TelemetryRow | null>(null);
  const [provenance, setProvenance] = useState<WriteCommandProvenance | null>(null);
  const genRef = useRef(generation);
  genRef.current = generation;

  const load = (signal?: AbortSignal) => {
    const status = pendingOnly ? "PENDING" : undefined;
    void listBatchProposals(batchId, status, signal).then(setProposals);
  };

  useEffect(() => {
    const controller = new AbortController();
    load(controller.signal);
    return () => controller.abort();
  }, [batchId, generation, pendingOnly]);

  useEffect(() => {
    return subscribeTelemetryStream({
      onBatchEvent: (event: BatchStreamEvent) => {
        if (!matchesBatchEventScope(event, siteId, lineId, batchId)) return;
        if (event.eventType === "PROPOSAL_CREATED") {
          load();
          return;
        }
        if (event.eventType === "PROPOSAL_UPDATED") {
          const id = event.proposal.proposalId;
          setProposals((prev) => {
            const exists = prev.some((p) => p.id === id);
            if (!exists) {
              load();
              return prev;
            }
            return prev.map((p) =>
              p.id === id
                ? {
                    ...p,
                    status: event.proposal.status,
                    commandId: event.proposal.commandId,
                    reviewedBy: event.proposal.reviewedBy,
                  }
                : p,
            );
          });
        }
      },
    });
  }, [siteId, lineId, batchId, pendingOnly]);

  const openWrite = (proposal: RecipeCommandProposalResponse) => {
    const { row, blockReason } = resolveWriteHandoffRow({
      tagCode: proposal.tagCode,
      registry,
      liveSamples,
      siteLifecycle,
      lineLifecycle,
    });
    if (blockReason || !row) return;
    setWriteRow(row);
    setProvenance({
      kind: "proposal",
      proposalId: proposal.id,
      ruleKey: proposal.ruleKey,
      proposedValue: proposal.proposedValue,
      defaultReason: proposal.reason,
    });
    setWriteOpen(true);
  };

  return (
    <section className="rounded-lg border border-border bg-card p-4" data-testid="proposals-panel">
      <div className="mb-2 flex items-center justify-between">
        <h3 className="text-sm font-medium">Pending proposals</h3>
        <Button type="button" size="sm" variant="secondary" onClick={() => setPendingOnly((p) => !p)}>
          {pendingOnly ? "PENDING only" : "All statuses"}
        </Button>
      </div>
      <ul className="space-y-2 text-sm">
        {proposals.map((p) => {
          const handoff = resolveWriteHandoffRow({
            tagCode: p.tagCode,
            registry,
            liveSamples,
            siteLifecycle,
            lineLifecycle,
          });
          const blocked = handoff.blockReason != null;
          return (
            <li key={p.id} className="border-t border-border pt-2">
              <p className="flex flex-wrap items-center gap-2 font-mono text-compact">
                {p.ruleKey} → {p.tagCode} = {p.proposedValue}
                <MvStatusPills
                  tagCode={p.tagCode}
                  registry={registry}
                  liveSamples={liveSamples}
                  siteLifecycle={siteLifecycle}
                  lineLifecycle={lineLifecycle}
                  edgeHealth={edgeHealth}
                />
              </p>
              <p className="text-muted-foreground">{p.reason}</p>
              <div className="mt-1 flex gap-2">
                <Button
                  type="button"
                  size="sm"
                  disabled={!canWrite || blocked || p.status !== "PENDING"}
                  title={blocked ? writeHandoffBlockMessage(handoff.blockReason!, entityLabels) : undefined}
                  onClick={() => openWrite(p)}
                >
                  Review &amp; Apply
                </Button>
                <Button
                  type="button"
                  size="sm"
                  variant="secondary"
                  onClick={() =>
                    void rejectBatchProposal(batchId, p.id, {
                      reviewNote: "Rejected from cockpit",
                    }).then(() => load())
                  }
                >
                  Reject
                </Button>
              </div>
            </li>
          );
        })}
      </ul>
      <WriteCommandModal
        open={writeOpen}
        onOpenChange={setWriteOpen}
        siteId={siteId}
        lineId={lineId}
        row={writeRow}
        liveRow={writeRow}
        provenance={provenance ?? undefined}
        lastCommandEvent={lastCommandEvent}
        onSubmitted={() => load()}
        onProvenanceConflict={() => load()}
      />
    </section>
  );
}