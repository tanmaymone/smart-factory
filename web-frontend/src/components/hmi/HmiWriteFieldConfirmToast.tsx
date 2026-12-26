"use client";

import { useEffect, useState } from "react";
import { CommandStatusPanel } from "@/components/write/CommandStatusPanel";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { CommandButtonWithInfo } from "@/components/help/CommandButtonWithInfo";
import { LabelWithInfo } from "@/components/help/LabelWithInfo";
import { Label } from "@/components/ui/label";
import { useAuth } from "@/components/AuthProvider";
import { submitCommand } from "@/lib/commands";
import {
  canSubmitCommand,
  resolveTargetValue,
  type TargetDraft,
} from "@/lib/targetValue";
import { writeBlock } from "@/lib/writeNodeGuard";
import type { CommandErrorResponse, CommandUpdateEvent, TelemetryRow } from "@/lib/types";
import { cn } from "@/lib/utils";

export type HmiWriteFieldPending = {
  elementId: string;
  row: TelemetryRow;
  previousValue: unknown;
  draft: TargetDraft;
  revert: () => void;
};

function formatValue(value: unknown): string {
  if (value === null || value === undefined) return "—";
  return String(value);
}

export function HmiWriteFieldConfirmToast({
  pending,
  siteId,
  lineId,
  liveRow,
  lastCommandEvent,
  onDismiss,
}: {
  pending: HmiWriteFieldPending | null;
  siteId: string;
  lineId: string;
  liveRow: TelemetryRow | null;
  lastCommandEvent: CommandUpdateEvent | null;
  onDismiss: () => void;
}) {
  const { state: authState } = useAuth();
  const [reason, setReason] = useState("");
  const [phase, setPhase] = useState<"idle" | "submitting" | "accepted" | "rejected">("idle");
  const [commandId, setCommandId] = useState<string | null>(null);
  const [approvalRequestId, setApprovalRequestId] = useState<string | null>(null);
  const [status, setStatus] = useState<string | null>(null);
  const [error, setError] = useState<CommandErrorResponse | null>(null);

  useEffect(() => {
    if (!pending) {
      setReason("");
      setPhase("idle");
      setCommandId(null);
      setApprovalRequestId(null);
      setStatus(null);
      setError(null);
      return;
    }
    setReason("");
    setPhase("idle");
    setCommandId(null);
    setApprovalRequestId(null);
    setStatus(null);
    setError(null);
  }, [pending?.elementId, pending?.row.tagCode]);

  useEffect(() => {
    if (!lastCommandEvent || !commandId) return;
    if (lastCommandEvent.commandId !== commandId) return;
    setStatus(lastCommandEvent.status);
    if (
      lastCommandEvent.status === "FAILED_EDGE" ||
      lastCommandEvent.status === "REJECTED_VALIDATION" ||
      lastCommandEvent.status === "REJECTED_INTERLOCK" ||
      lastCommandEvent.status === "TIMEOUT"
    ) {
      setError({
        code: lastCommandEvent.status,
        message: lastCommandEvent.errorMessage ?? lastCommandEvent.status,
        commandId,
        fieldErrors: [],
      });
      pending?.revert();
    }
    if (lastCommandEvent.status === "ACKED") {
      onDismiss();
    }
  }, [lastCommandEvent, commandId, pending, onDismiss]);

  if (!pending) return null;

  const row = pending.row;
  const live = liveRow ?? row;
  const blockReason = writeBlock(live);
  const operatorId =
    authState.status === "authenticated" ? authState.user.actorId : "";
  const confirmed = true;
  const ready =
    canSubmitCommand({ draft: pending.draft, reason, confirmed }) &&
    !blockReason &&
    Boolean(operatorId) &&
    Boolean(row.tagId);

  const cancel = () => {
    pending.revert();
    onDismiss();
  };

  const onSave = async () => {
    if (!ready || phase === "submitting" || !row.tagId) return;
    setPhase("submitting");
    setStatus("Submitting");
    setError(null);
    const result = await submitCommand({
      siteId,
      lineId,
      tagId: row.tagId,
      tagCode: row.tagCode,
      targetValue: resolveTargetValue(pending.draft),
      reason: reason.trim(),
    });
    if (result.ok) {
      setPhase("accepted");
      setCommandId(result.response.commandId ?? null);
      setApprovalRequestId(result.response.approvalRequestId ?? null);
      setStatus(result.response.status);
      return;
    }
    setPhase("rejected");
    setCommandId(result.error.commandId);
    setStatus(result.error.code);
    setError(result.error);
    pending.revert();
  };

  const targetLabel = formatValue(resolveTargetValue(pending.draft));
  const minMax =
    row.minValue != null || row.maxValue != null
      ? `${row.minValue ?? "—"} … ${row.maxValue ?? "—"}`
      : null;

  return (
    <div
      role="status"
      aria-live="polite"
      data-testid="hmi-write-field-toast"
      className={cn(
        "fixed bottom-6 right-6 z-50 w-[min(100vw-2rem,22rem)] rounded-sm border border-border bg-card p-4 shadow-[inset_0_1px_0_0_rgba(255,255,255,0.06)]",
      )}
    >
      <p className="font-display text-sm font-medium tracking-wide text-foreground">
        Save tag write
      </p>
      <p className="mt-1 text-sm text-muted-foreground">
        <span className="mono font-mono text-foreground">{row.tagCode}</span>
      </p>
      <dl className="mono mt-2 space-y-1 font-mono text-compact tabular-nums text-sm">
        <div className="flex justify-between gap-2">
          <dt className="text-muted-foreground">Was</dt>
          <dd className="text-cyan-400">{formatValue(pending.previousValue)}</dd>
        </div>
        <div className="flex justify-between gap-2">
          <dt className="text-muted-foreground">New</dt>
          <dd className="text-cyan-400">{targetLabel}</dd>
        </div>
        {minMax ? (
          <div className="flex justify-between gap-2">
            <dt className="text-muted-foreground">Bounds</dt>
            <dd className="text-muted-foreground">{minMax}</dd>
          </div>
        ) : null}
      </dl>
      <div className="mt-3 flex flex-col gap-1.5">
        <LabelWithInfo
          termId="write.logbook-reason"
          htmlFor="hmi-write-field-reason"
          labelClassName="text-xs"
        >
          Logbook reason
        </LabelWithInfo>
        <Input
          id="hmi-write-field-reason"
          className="text-sm"
          value={reason}
          onChange={(e) => setReason(e.target.value)}
          disabled={phase === "submitting"}
        />
      </div>
      <CommandStatusPanel
        phase={phase}
        commandId={commandId}
        approvalRequestId={approvalRequestId}
        status={status}
        error={error}
        blockReason={blockReason}
      />
      <div className="mt-3 flex justify-end gap-2">
        <Button type="button" variant="secondary" size="sm" onClick={cancel} disabled={phase === "submitting"}>
          Cancel
        </Button>
        <CommandButtonWithInfo
          termIds={
            row.critical
              ? (["write.governed-modal", "write.request-approval"] as const)
              : (["write.governed-modal", "write.submit-command"] as const)
          }
        >
          <Button
            type="button"
            size="sm"
            onClick={() => void onSave()}
            disabled={!ready || phase === "submitting"}
          >
            {row.critical ? "Request approval" : "Save"}
          </Button>
        </CommandButtonWithInfo>
      </div>
    </div>
  );
}