"use client";

import { useEffect, useMemo, useState } from "react";
import { CommandStatusPanel } from "@/components/write/CommandStatusPanel";
import { TargetValueField } from "@/components/write/TargetValueField";
import {
  WriteSnapshotPanel,
  type WriteSnapshot,
} from "@/components/write/WriteSnapshotPanel";
import { Button } from "@/components/ui/button";
import { Checkbox } from "@/components/ui/checkbox";
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogFooter,
  DialogHeader,
  DialogTitle,
} from "@/components/ui/dialog";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { CommandButtonWithInfo } from "@/components/help/CommandButtonWithInfo";
import { InfoDisclosure } from "@/components/help/InfoDisclosure";
import { LabelWithInfo } from "@/components/help/LabelWithInfo";
import { useAuth } from "@/components/AuthProvider";
import { submitCommand } from "@/lib/commands";
import {
  canSubmitCommand,
  emptyTargetDraft,
  resolveTargetValue,
  targetDraftFromValue,
  type TargetDraft,
} from "@/lib/targetValue";
import { writeBlock } from "@/lib/writeNodeGuard";
import type {
  CommandAcceptedResponse,
  CommandErrorResponse,
  CommandUpdateEvent,
  TelemetryRow,
} from "@/lib/types";

export type WriteCommandProvenance =
  | {
      kind: "proposal";
      proposalId: string;
      ruleKey: string;
      proposedValue: unknown;
      defaultReason: string;
    }
  | {
      kind: "ai";
      aiSuggestionId: string;
      aiSuggestionActionIndex: number;
      proposedValue: unknown;
      defaultReason: string;
      modelId: string;
    };

const PROVENANCE_CONFLICT_CODES = new Set([
  "PROPOSAL_MISMATCH",
  "AI_SUGGESTION_MISMATCH",
  "AI_SUGGESTION_GUARDRAIL_BLOCKED",
  "PROPOSAL_NOT_PENDING",
  "PROPOSAL_EXPIRED",
  "AI_SUGGESTION_NOT_PENDING",
  "AI_SUGGESTION_EXPIRED",
  "BATCH_NOT_ACTIVE_FOR_AI",
  "BATCH_PHASE_CHANGED",
]);

export function WriteCommandModal({
  open,
  row,
  siteId,
  lineId,
  liveRow,
  lastCommandEvent,
  provenance,
  initialTarget,
  onSubmitted,
  onProvenanceConflict,
  onOpenChange,
}: {
  open: boolean;
  row: TelemetryRow | null;
  siteId: string;
  lineId: string;
  liveRow: TelemetryRow | null;
  lastCommandEvent: CommandUpdateEvent | null;
  provenance?: WriteCommandProvenance | null;
  initialTarget?: number | null;
  onSubmitted?: (response: CommandAcceptedResponse) => void;
  onProvenanceConflict?: (code: string) => void;
  onOpenChange: (open: boolean) => void;
}) {
  const [snapshot, setSnapshot] = useState<WriteSnapshot | null>(null);
  const [draft, setDraft] = useState<TargetDraft>(emptyTargetDraft(null));
  const [reason, setReason] = useState("");
  const { state: authState } = useAuth();
  const [confirmed, setConfirmed] = useState(false);
  const [phase, setPhase] = useState<"idle" | "submitting" | "accepted" | "rejected">(
    "idle",
  );
  const [commandId, setCommandId] = useState<string | null>(null);
  const [approvalRequestId, setApprovalRequestId] = useState<string | null>(null);
  const [status, setStatus] = useState<string | null>(null);
  const [error, setError] = useState<CommandErrorResponse | null>(null);

  useEffect(() => {
    if (!open || !row) {
      return;
    }
    setSnapshot({
      value: row.value,
      quality: row.quality,
      minValue: row.minValue,
      maxValue: row.maxValue,
      unit: row.unit,
    });
    if (provenance) {
      setDraft(targetDraftFromValue(row.dataType, provenance.proposedValue));
      setReason(provenance.defaultReason);
    } else if (initialTarget != null && Number.isFinite(initialTarget)) {
      setDraft(targetDraftFromValue(row.dataType, initialTarget));
      setReason("");
    } else {
      setDraft(emptyTargetDraft(row.dataType));
      setReason("");
    }
    setConfirmed(false);
    setPhase("idle");
    setCommandId(null);
    setApprovalRequestId(null);
    setStatus(null);
    setError(null);
  }, [open, row, provenance, initialTarget]);

  useEffect(() => {
    if (!lastCommandEvent || !commandId) {
      return;
    }
    if (lastCommandEvent.commandId !== commandId) {
      return;
    }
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
    }
  }, [lastCommandEvent, commandId]);

  const liveDrift = useMemo(() => {
    if (!snapshot || !liveRow) {
      return null;
    }
    const changed =
      liveRow.value !== snapshot.value ||
      liveRow.quality !== snapshot.quality ||
      liveRow.minValue !== snapshot.minValue ||
      liveRow.maxValue !== snapshot.maxValue;
    return changed ? liveRow : null;
  }, [snapshot, liveRow]);

  const blockReason = writeBlock(liveRow ?? row);
  const operatorId =
    authState.status === "authenticated" ? authState.user.actorId : "";
  const ready = canSubmitCommand({ draft, reason, confirmed }) && !blockReason && Boolean(operatorId);

  const onSubmit = async () => {
    if (!row?.tagId || !ready || phase === "submitting") {
      return;
    }
    setPhase("submitting");
    setStatus("Submitting");
    setError(null);
    const result = await submitCommand({
      siteId,
      lineId,
      tagId: row.tagId,
      tagCode: row.tagCode,
      targetValue: resolveTargetValue(draft),
      reason,
      proposalId: provenance?.kind === "proposal" ? provenance.proposalId : undefined,
      aiSuggestionId: provenance?.kind === "ai" ? provenance.aiSuggestionId : undefined,
      aiSuggestionActionIndex:
        provenance?.kind === "ai" ? provenance.aiSuggestionActionIndex : undefined,
    });
    if (result.ok) {
      setPhase("accepted");
      setCommandId(result.response.commandId ?? null);
      setApprovalRequestId(result.response.approvalRequestId ?? null);
      setStatus(result.response.status);
      onSubmitted?.(result.response);
      return;
    }
    setPhase("rejected");
    setCommandId(result.error.commandId);
    setStatus(result.error.code);
    setError(result.error);
    if (PROVENANCE_CONFLICT_CODES.has(result.error.code)) {
      onProvenanceConflict?.(result.error.code);
    }
  };

  return (
    <Dialog open={open} onOpenChange={onOpenChange}>
      <DialogContent>
        <DialogHeader>
          <DialogTitle>Governed write</DialogTitle>
          <DialogDescription>
            Confirm setpoint for{" "}
            <span className="mono font-mono text-foreground">{row?.tagCode}</span>
          </DialogDescription>
        </DialogHeader>

        <div className="space-y-3 text-sm">
          {provenance ? (
            <div className="rounded-md border border-border bg-card/60 px-3 py-2 text-compact text-muted-foreground">
              {provenance.kind === "proposal" ? (
                <p>
                  Recipe proposal{" "}
                  <span className="font-mono text-foreground">{provenance.ruleKey}</span>
                </p>
              ) : (
                <p>
                  AI-assisted action from{" "}
                  <span className="font-mono text-foreground">{provenance.modelId}</span>
                </p>
              )}
            </div>
          ) : null}
          {row?.critical ? (
            <div className="flex items-start gap-1 rounded-md border border-amber-500/40 bg-amber-500/10 px-3 py-2 text-sm text-amber-200">
              <span>Requires approver sign-off before PLC write.</span>
              <InfoDisclosure termId="write.critical-approval" className="h-6 w-6 shrink-0" />
            </div>
          ) : null}
          <WriteSnapshotPanel snapshot={snapshot} liveDrift={liveDrift} />
          <TargetValueField
            draft={draft}
            onChange={setDraft}
            disabled={phase === "submitting"}
          />
          <div className="flex flex-col gap-1.5">
            <div className="inline-flex items-center gap-1">
              <Label>Operator</Label>
              <InfoDisclosure termId="write.operator" className="h-6 w-6" />
            </div>
            <p className="mono font-mono tabular-nums text-sm text-foreground">
              {operatorId || "—"}
            </p>
          </div>
          <div className="flex flex-col gap-1.5">
            <LabelWithInfo termId="write.logbook-reason" htmlFor="reason">
              Logbook reason
            </LabelWithInfo>
            <Input
              id="reason"
              value={reason}
              onChange={(event) => setReason(event.target.value)}
              disabled={phase === "submitting"}
              placeholder="Why is this write required?"
            />
          </div>
          <div className="flex items-start gap-2 text-secondary-foreground">
            <Checkbox
              id="write-confirm-interlock"
              checked={confirmed}
              onCheckedChange={(value) => setConfirmed(value === true)}
              disabled={phase === "submitting"}
              className="mt-0.5"
            />
            <div className="flex flex-1 items-start gap-1">
              <label htmlFor="write-confirm-interlock" className="cursor-pointer text-sm">
                I confirm this write is within process limits and PLC interlocks remain
                authoritative.
              </label>
              <InfoDisclosure termId="write.confirm-interlock" className="mt-0.5 shrink-0" />
            </div>
          </div>
          <CommandStatusPanel
            phase={phase}
            commandId={commandId}
            approvalRequestId={approvalRequestId}
            status={status}
            error={error}
            blockReason={blockReason}
          />
        </div>

        <DialogFooter>
          <Button variant="secondary" onClick={() => onOpenChange(false)}>
            Close
          </Button>
          <CommandButtonWithInfo
            termIds={
              row?.critical
                ? (["write.governed-modal", "write.request-approval"] as const)
                : (["write.governed-modal", "write.submit-command"] as const)
            }
          >
            <Button
              onClick={() => void onSubmit()}
              disabled={!ready || phase === "submitting"}
            >
              {phase === "submitting"
                ? "Submitting…"
                : row?.critical
                  ? "Request approval"
                  : "Submit command"}
            </Button>
          </CommandButtonWithInfo>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  );
}
