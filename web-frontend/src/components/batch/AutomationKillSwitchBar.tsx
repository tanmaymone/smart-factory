"use client";

import { useEffect, useState } from "react";
import { Button } from "@/components/ui/button";
import { Checkbox } from "@/components/ui/checkbox";
import { Label } from "@/components/ui/label";
import { matchesBatchEventScope } from "@/lib/batchEventScope";
import type { BatchStreamEvent } from "@/lib/batchStreamTypes";
import { circuitOpenBannerCopy } from "@/lib/recipePlainLanguage";
import {
  putBatchAutomation,
  putLineAutomationPolicy,
  type RecipeApiError,
} from "@/lib/recipeApi";
import type {
  AutoControlReadinessResponse,
  BatchAutomationStatusResponse,
  LineAutomationPolicyResponse,
} from "@/lib/recipeTypes";
import {
  linePolicyLabel,
  resolveEntityLabels,
  toggleLinePolicyLabel,
  type ResolvedEntityLabels,
} from "@/lib/entityLabels";
import { subscribeTelemetryStream } from "@/lib/telemetryStreamHub";

export function AutomationKillSwitchBar({
  siteId,
  lineId,
  batchId,
  entityLabels = resolveEntityLabels(null),
  linePolicy,
  batchAutomation,
  readiness,
  canWriteLine,
  canWriteBatch,
  onResync,
}: {
  siteId: string;
  lineId: string;
  batchId: string;
  entityLabels?: ResolvedEntityLabels;
  linePolicy: LineAutomationPolicyResponse | null;
  batchAutomation: BatchAutomationStatusResponse | null;
  readiness: AutoControlReadinessResponse | null;
  canWriteLine: boolean;
  canWriteBatch: boolean;
  onResync: () => void;
}) {
  const [error, setError] = useState<RecipeApiError | null>(null);
  const [localBatch, setLocalBatch] = useState(batchAutomation);

  useEffect(() => {
    setLocalBatch(batchAutomation);
  }, [batchAutomation]);

  useEffect(() => {
    return subscribeTelemetryStream({
      onBatchEvent: (event: BatchStreamEvent) => {
        if (!matchesBatchEventScope(event, siteId, lineId, batchId)) return;
        if (event.eventType !== "AUTO_CIRCUIT_OPEN") return;
        setLocalBatch((prev) =>
          prev
            ? {
                ...prev,
                circuitOpen: true,
                batchAutoCommandEnabled: false,
                effectiveAutoCommandArmed: false,
                consecutiveAutoFailures: event.circuitBreaker.consecutiveFailures,
                circuitBreakerThreshold: event.circuitBreaker.threshold,
              }
            : prev,
        );
      },
    });
  }, [siteId, lineId, batchId]);

  const circuitOpen = localBatch?.circuitOpen ?? false;
  const batchEnabled = localBatch?.batchAutoCommandEnabled ?? false;

  return (
    <section
      className="rounded-lg border border-border bg-card p-4"
      data-testid="kill-switch-bar"
    >
      <h3 className="text-sm font-medium">Auto-Control</h3>
      <div className="mt-3 flex flex-wrap items-center justify-between gap-3 rounded border border-border px-3 py-2">
        <Label className="text-sm">Batch Auto-Control</Label>
        <Checkbox
          checked={batchEnabled}
          disabled={!canWriteBatch || circuitOpen}
          onCheckedChange={(v) =>
            void putBatchAutomation(batchId, { autoCommandEnabled: v === true })
              .then((status) => {
                setLocalBatch(status);
                onResync();
              })
              .catch((e) => setError(e as RecipeApiError))
          }
        />
      </div>
      <p className="mt-2 text-sm text-muted-foreground">
        {linePolicyLabel(entityLabels)}:{" "}
        {linePolicy?.lineAutoCommandEnabled ? "enabled" : "disabled"}
        {canWriteLine ? (
          <Button
            type="button"
            variant="secondary"
            size="sm"
            className="ml-2"
            onClick={() =>
              void putLineAutomationPolicy(siteId, lineId, {
                autoCommandEnabled: !linePolicy?.lineAutoCommandEnabled,
              })
                .then(onResync)
                .catch((e) => setError(e as RecipeApiError))
            }
          >
            {toggleLinePolicyLabel(entityLabels)}
          </Button>
        ) : null}
      </p>
      {readiness?.blockers?.length ? (
        <ul className="mt-3 space-y-1 text-sm" data-testid="auto-control-blockers">
          {readiness.blockers!.map((b) => (
            <li key={b.code} className="text-amber-400/90">
              {b.message}
            </li>
          ))}
        </ul>
      ) : readiness?.ready ? (
        <p className="mt-2 text-sm text-muted-foreground">Ready for automatic writes when batch toggle is on.</p>
      ) : null}
      {circuitOpen ? (
        <div className="glow-red mt-3 rounded-md border border-rose-500/50 bg-rose-500/10 p-3 text-sm">
          {circuitOpenBannerCopy()}
          {canWriteBatch ? (
            <Button
              type="button"
              className="ml-2"
              size="sm"
              data-testid="manual-rearm"
              onClick={() =>
                void putBatchAutomation(batchId, { autoCommandEnabled: true })
                  .then((status) => {
                    setLocalBatch(status);
                    onResync();
                  })
                  .catch((e) => setError(e as RecipeApiError))
              }
            >
              Resume
            </Button>
          ) : null}
        </div>
      ) : null}
      {error ? (
        <p className="mt-2 text-sm text-rose-400">
          {error.code}: {error.message}
        </p>
      ) : null}
    </section>
  );
}