"use client";

import { useEffect, useState } from "react";
import { Button } from "@/components/ui/button";
import { Checkbox } from "@/components/ui/checkbox";
import { Label } from "@/components/ui/label";
import { matchesBatchEventScope } from "@/lib/batchEventScope";
import type { BatchStreamEvent } from "@/lib/batchStreamTypes";
import {
  putBatchAutomation,
  putLineAutomationPolicy,
  type RecipeApiError,
} from "@/lib/recipeApi";
import type {
  BatchAutomationStatusResponse,
  LineAutomationPolicyResponse,
} from "@/lib/recipeTypes";
import { subscribeTelemetryStream } from "@/lib/telemetryStreamHub";

export function AutomationKillSwitchBar({
  siteId,
  lineId,
  batchId,
  linePolicy,
  batchAutomation,
  canWriteLine,
  canWriteBatch,
  onResync,
}: {
  siteId: string;
  lineId: string;
  batchId: string;
  linePolicy: LineAutomationPolicyResponse | null;
  batchAutomation: BatchAutomationStatusResponse | null;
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

  return (
    <section
      className="rounded-lg border border-border bg-card p-4"
      data-testid="kill-switch-bar"
    >
      <h3 className="text-sm font-medium">Automation kill switches</h3>
      <div className="mt-3 grid gap-3 sm:grid-cols-3">
        <KillRow
          label="Global AUTO"
          checked={linePolicy?.globalAutoCommandEnabled ?? false}
          disabled
          onCheckedChange={() => {}}
        />
        <KillRow
          label="Line AUTO"
          checked={linePolicy?.lineAutoCommandEnabled ?? false}
          disabled={!canWriteLine}
          onCheckedChange={(v) =>
            void putLineAutomationPolicy(siteId, lineId, { autoCommandEnabled: v })
              .then(onResync)
              .catch((e) => setError(e as RecipeApiError))
          }
        />
        <KillRow
          label="Batch AUTO"
          checked={localBatch?.batchAutoCommandEnabled ?? false}
          disabled={!canWriteBatch || circuitOpen}
          onCheckedChange={(v) =>
            void putBatchAutomation(batchId, { autoCommandEnabled: v })
              .then((status) => {
                setLocalBatch(status);
                onResync();
              })
              .catch((e) => setError(e as RecipeApiError))
          }
        />
      </div>
      {circuitOpen ? (
        <div className="glow-red mt-3 rounded-md border border-rose-500/50 bg-rose-500/10 p-3 text-sm">
          Circuit open — auto commands disarmed.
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
              Manual re-arm
            </Button>
          ) : null}
        </div>
      ) : null}
      {localBatch ? (
        <p className="mt-2 text-compact text-muted-foreground">
          Effective armed: {String(localBatch.effectiveAutoCommandArmed)}
        </p>
      ) : null}
      {error ? (
        <p className="mt-2 text-sm text-rose-400">
          {error.code}: {error.message}
        </p>
      ) : null}
    </section>
  );
}

function KillRow({
  label,
  checked,
  disabled,
  onCheckedChange,
}: {
  label: string;
  checked: boolean;
  disabled: boolean;
  onCheckedChange: (v: boolean) => void;
}) {
  return (
    <div className="flex items-center justify-between gap-2 rounded border border-border px-3 py-2">
      <Label className="text-sm">{label}</Label>
      <Checkbox
        checked={checked}
        disabled={disabled}
        onCheckedChange={(v) => onCheckedChange(v === true)}
      />
    </div>
  );
}