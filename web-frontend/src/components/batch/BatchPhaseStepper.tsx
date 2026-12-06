"use client";

import { useState } from "react";
import { Button } from "@/components/ui/button";
import { StatusLedBadge } from "@/components/ui/status-led-badge";
import {
  abortBatch,
  completeBatch,
  listBatchPhaseHistory,
  pauseBatch,
  resumeBatch,
  transitionBatchPhase,
  type RecipeApiError,
} from "@/lib/recipeApi";
import { MvStatusPills } from "@/components/batch/MvStatusPills";
import type {
  BatchPhaseHistoryResponse,
  BatchRunResponse,
  RecipePhaseResponse,
} from "@/lib/recipeTypes";
import type {
  EdgeHealthState,
  LatestTagState,
  RegistryLifecycle,
  TagMapping,
} from "@/lib/types";
import { useEffect } from "react";

export function BatchPhaseStepper({
  batch,
  phases,
  canOperate,
  scopeActive,
  registry,
  liveSamples,
  siteLifecycle,
  lineLifecycle,
  edgeHealth,
  onRefresh,
}: {
  batch: BatchRunResponse;
  phases: RecipePhaseResponse[];
  canOperate: boolean;
  scopeActive: boolean;
  registry: TagMapping[];
  liveSamples: Record<string, LatestTagState>;
  siteLifecycle?: RegistryLifecycle | null;
  lineLifecycle?: RegistryLifecycle | null;
  edgeHealth?: EdgeHealthState | null;
  onRefresh: () => void;
}) {
  const [history, setHistory] = useState<BatchPhaseHistoryResponse[]>([]);
  const [error, setError] = useState<RecipeApiError | null>(null);
  const [targetPhaseId, setTargetPhaseId] = useState("");

  useEffect(() => {
    void listBatchPhaseHistory(batch.id).then(setHistory);
  }, [batch.id, batch.currentPhaseId]);

  const run = async (fn: () => Promise<unknown>) => {
    try {
      await fn();
      onRefresh();
    } catch (e) {
      setError(e as RecipeApiError);
    }
  };

  return (
    <section className="rounded-lg border border-border bg-card p-4" data-testid="batch-phase-stepper">
      <div className="flex flex-wrap items-center gap-2">
        <h3 className="text-sm font-medium">
          Batch {batch.batchCode} · {batch.status}
        </h3>
        {batch.currentPhase ? (
          <StatusLedBadge tone="good">{batch.currentPhase.phaseCode}</StatusLedBadge>
        ) : null}
      </div>
      {batch.currentPhaseId ? (
        <div className="mt-2 space-y-1">
          <p className="text-compact text-muted-foreground">Phase allowed MVs</p>
          <ul className="space-y-1">
            {(phases.find((p) => p.id === batch.currentPhaseId)?.allowedManipulatedTags ?? []).map((tagCode) => (
              <li key={tagCode} className="flex flex-wrap items-center gap-2 font-mono text-compact">
                {tagCode}
                <MvStatusPills
                  tagCode={tagCode}
                  registry={registry}
                  liveSamples={liveSamples}
                  siteLifecycle={siteLifecycle}
                  lineLifecycle={lineLifecycle}
                  edgeHealth={edgeHealth}
                />
              </li>
            ))}
          </ul>
        </div>
      ) : null}
      <ol className="mt-3 flex flex-wrap gap-2">
        {phases.map((phase) => (
          <li
            key={phase.id}
            className={`rounded border px-2 py-1 text-compact ${batch.currentPhaseId === phase.id ? "border-cyan-500/50 text-cyan-400" : "border-border"}`}
          >
            {phase.sequenceOrder}. {phase.phaseCode}
          </li>
        ))}
      </ol>
      {canOperate && scopeActive ? (
        <div className="mt-3 flex flex-wrap items-center gap-2">
          <select
            className="rounded border border-border bg-background px-2 py-1 text-sm"
            value={targetPhaseId}
            onChange={(e) => setTargetPhaseId(e.target.value)}
          >
            <option value="">Transition to…</option>
            {phases.map((p) => (
              <option key={p.id} value={p.id}>
                {p.phaseCode}
              </option>
            ))}
          </select>
          <Button
            type="button"
            size="sm"
            disabled={!targetPhaseId}
            onClick={() =>
              void run(() => transitionBatchPhase(batch.id, { toPhaseId: targetPhaseId }))
            }
          >
            Transition
          </Button>
          <Button type="button" size="sm" variant="secondary" onClick={() => void run(() => pauseBatch(batch.id))}>
            Pause
          </Button>
          <Button type="button" size="sm" variant="secondary" onClick={() => void run(() => resumeBatch(batch.id))}>
            Resume
          </Button>
          <Button
            type="button"
            size="sm"
            variant="secondary"
            onClick={() => void run(() => completeBatch(batch.id, { outcomeGrade: "A", notes: null }))}
          >
            Complete
          </Button>
          <Button type="button" size="sm" variant="danger" onClick={() => void run(() => abortBatch(batch.id))}>
            Abort
          </Button>
        </div>
      ) : null}
      <details className="mt-3 text-sm">
        <summary className="cursor-pointer text-muted-foreground">Phase history</summary>
        <ul className="mt-2 space-y-1">
          {history.map((h) => (
            <li key={h.id} className="font-mono text-compact">
              {h.transitionedAt}: {h.fromPhaseCode ?? "—"} → {h.toPhaseCode}{" "}
              <StatusLedBadge tone="idle">{h.transitionSource}</StatusLedBadge>
            </li>
          ))}
        </ul>
      </details>
      {error ? (
        <p className="mt-2 text-sm text-rose-400">
          {error.code}: {error.message}
        </p>
      ) : null}
    </section>
  );
}