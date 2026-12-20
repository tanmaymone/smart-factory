"use client";

import { useState } from "react";
import { useShiftReportConsole } from "@/components/shiftreport/ShiftReportContext";
import { InfoDisclosure } from "@/components/help/InfoDisclosure";
import { Button } from "@/components/ui/button";
import { Checkbox } from "@/components/ui/checkbox";
import { Input } from "@/components/ui/input";
import {
  addShiftRecipient,
  deleteShiftRecipient,
  ShiftReportApiError,
  updateShiftRecipient,
} from "@/lib/shiftReportApi";
import type { RecipientDraft } from "@/lib/shiftReportTypes";

function newDraft(email: string): RecipientDraft {
  return { email, enabled: true, clientKey: crypto.randomUUID() };
}

export function ShiftRecipientList() {
  const ctx = useShiftReportConsole();
  const [email, setEmail] = useState("");
  const [emailError, setEmailError] = useState<string | null>(null);
  const [actionBusy, setActionBusy] = useState<string | null>(null);

  const canMutateList =
    ctx.canAdmin && !ctx.mutationsDisabled && !ctx.submitting && !ctx.suspendRecipientFetch;
  const hasSchedule = Boolean(ctx.selectedScheduleId);

  const commitIfCurrent = (args: {
    startScopeGen: number;
    startRecipientGen: number;
    targetScheduleId: string | null;
    apply: () => void;
  }) => {
    if (ctx.scopeGenRef.current !== args.startScopeGen) return;
    if (ctx.recipientGenRef.current !== args.startRecipientGen) return;
    if (ctx.selectedScheduleIdRef.current !== args.targetScheduleId) return;
    args.apply();
  };

  const addDraft = () => {
    if (!email.trim()) return;
    ctx.setPendingRecipientDrafts([...ctx.pendingRecipientDrafts, newDraft(email.trim())]);
    setEmail("");
    setEmailError(null);
  };

  const onAddPersisted = async () => {
    if (!hasSchedule || !ctx.selectedScheduleId) return;
    const targetScheduleId = ctx.selectedScheduleId;
    const startScopeGen = ctx.scopeGenRef.current;
    const startRecipientGen = ctx.recipientGenRef.current;
    setActionBusy("add");
    try {
      const row = await addShiftRecipient(targetScheduleId, {
        email: email.trim(),
        enabled: true,
      });
      commitIfCurrent({
        startScopeGen,
        startRecipientGen,
        targetScheduleId,
        apply: () => {
          ctx.setLocalRecipients((list) => [...list, row]);
          const enabledCount = [...ctx.localRecipients, row].filter((r) => r.enabled).length;
          ctx.setRecipientsState({
            scheduleId: targetScheduleId,
            loading: false,
            enabledCount,
          });
          setEmail("");
        },
      });
    } catch (err) {
      if (err instanceof ShiftReportApiError) {
        if (err.status === 503 && err.body.code === "SHIFT_REPORTS_DISABLED") {
          ctx.setMutationsDisabled(true);
          ctx.setBanner(err.body.message);
        } else if (err.body.fieldErrors.some((f) => f.field === "email")) {
          setEmailError(err.body.fieldErrors.find((f) => f.field === "email")?.message ?? null);
        } else {
          ctx.setBanner(`${err.body.code}: ${err.body.message}`);
        }
      } else {
        ctx.handleApiError(err);
      }
    } finally {
      setActionBusy(null);
    }
  };

  const toggleEnabled = async (recipientId: string, nextEmail: string, enabled: boolean) => {
    if (!hasSchedule || !ctx.selectedScheduleId) return;
    const targetScheduleId = ctx.selectedScheduleId;
    const startScopeGen = ctx.scopeGenRef.current;
    const startRecipientGen = ctx.recipientGenRef.current;
    setActionBusy(recipientId);
    try {
      const row = await updateShiftRecipient(targetScheduleId, recipientId, {
        email: nextEmail,
        enabled,
      });
      commitIfCurrent({
        startScopeGen,
        startRecipientGen,
        targetScheduleId,
        apply: () => {
          ctx.setLocalRecipients((list) =>
            list.map((r) => (r.id === row.id ? row : r)),
          );
          const enabledCount = ctx.localRecipients
            .map((r) => (r.id === row.id ? row : r))
            .filter((r) => r.enabled).length;
          ctx.setRecipientsState({
            scheduleId: targetScheduleId,
            loading: false,
            enabledCount,
          });
        },
      });
    } catch (err) {
      ctx.handleApiError(err);
    } finally {
      setActionBusy(null);
    }
  };

  const removeRecipient = async (recipientId: string) => {
    if (!hasSchedule || !ctx.selectedScheduleId) return;
    const targetScheduleId = ctx.selectedScheduleId;
    const startScopeGen = ctx.scopeGenRef.current;
    const startRecipientGen = ctx.recipientGenRef.current;
    setActionBusy(recipientId);
    try {
      await deleteShiftRecipient(targetScheduleId, recipientId);
      commitIfCurrent({
        startScopeGen,
        startRecipientGen,
        targetScheduleId,
        apply: () => {
          const next = ctx.localRecipients.filter((r) => r.id !== recipientId);
          ctx.setLocalRecipients(next);
          ctx.setRecipientsState({
            scheduleId: targetScheduleId,
            loading: false,
            enabledCount: next.filter((r) => r.enabled).length,
          });
        },
      });
    } catch (err) {
      ctx.handleApiError(err);
    } finally {
      setActionBusy(null);
    }
  };

  return (
    <div className="flex flex-col gap-3 rounded-md border border-border bg-card p-4">
      <div className="flex items-center gap-1">
        <h3 className="font-display text-sm font-semibold uppercase tracking-wide">Recipients</h3>
        <InfoDisclosure termId="shift.recipients" className="h-6 w-6" />
      </div>
      {!hasSchedule && ctx.pendingRecipientDrafts.length === 0 ? (
        <p className="text-sm text-muted-foreground">
          Save the schedule or add draft recipients before create.
        </p>
      ) : null}
      <ul className="flex flex-col gap-2 text-sm">
        {ctx.pendingRecipientDrafts.map((d) => (
          <li key={d.clientKey} className="flex items-center justify-between gap-2 text-muted-foreground">
            <span className="font-mono">{d.email}</span>
            <span className="text-xs">Pending</span>
          </li>
        ))}
        {ctx.localRecipients.map((r) => (
          <li key={r.id} className="flex items-center justify-between gap-2">
            <span className="font-mono text-sm">{r.email}</span>
            <div className="flex items-center gap-2">
              <Checkbox
                checked={r.enabled}
                disabled={!canMutateList || actionBusy === r.id}
                onCheckedChange={(c) => void toggleEnabled(r.id, r.email, c === true)}
              />
              {canMutateList ? (
                <Button
                  type="button"
                  size="sm"
                  variant="ghost"
                  disabled={actionBusy === r.id}
                  onClick={() => void removeRecipient(r.id)}
                >
                  Remove
                </Button>
              ) : null}
            </div>
          </li>
        ))}
      </ul>
      {ctx.canAdmin ? (
        <div className="flex flex-wrap items-end gap-2">
          <Input
            type="email"
            placeholder="email@plant.local"
            value={email}
            disabled={!canMutateList && !hasSchedule}
            onChange={(e) => setEmail(e.target.value)}
          />
          <Button
            type="button"
            size="sm"
            disabled={ctx.mutationsDisabled || ctx.submitting || !email.trim()}
            onClick={() => (hasSchedule ? void onAddPersisted() : addDraft())}
          >
            Add
          </Button>
        </div>
      ) : null}
      {emailError ? <p className="text-xs text-rose-400">{emailError}</p> : null}
    </div>
  );
}