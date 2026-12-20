"use client";

import { useEffect, useState } from "react";
import { Button } from "@/components/ui/button";
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogFooter,
  DialogHeader,
  DialogTitle,
} from "@/components/ui/dialog";
import { Input } from "@/components/ui/input";
import { CommandButtonWithInfo } from "@/components/help/CommandButtonWithInfo";
import { LabelWithInfo } from "@/components/help/LabelWithInfo";
import { Label } from "@/components/ui/label";
import { Textarea } from "@/components/ui/textarea";
import { createCorrectionRequest, parseLogbookError } from "@/lib/logbookApi";
import type { CorrectionAction, CorrectionModalReading, LogbookErrorResponse } from "@/lib/logbookTypes";

export function LogbookCorrectionRequestModal({
  open,
  onOpenChange,
  reading,
  onSubmitted,
  fieldTheme,
}: {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  reading: CorrectionModalReading | null;
  onSubmitted?: () => void;
  fieldTheme?: boolean;
}) {
  const [action, setAction] = useState<CorrectionAction>("UPDATE");
  const [proposed, setProposed] = useState("");
  const [reason, setReason] = useState("");
  const [error, setError] = useState<LogbookErrorResponse | null>(null);
  const [submitting, setSubmitting] = useState(false);

  useEffect(() => {
    if (!open) {
      setAction("UPDATE");
      setProposed("");
      setReason("");
      setError(null);
      setSubmitting(false);
    }
  }, [open]);

  const canSubmit =
    reason.trim().length > 0 && (action === "DELETE" || proposed.trim().length > 0) && !submitting;

  const submit = async () => {
    if (!reading || !canSubmit) return;
    setSubmitting(true);
    setError(null);
    try {
      await createCorrectionRequest({
        readingId: reading.readingId,
        action,
        proposedValueText: action === "UPDATE" ? proposed.trim() : null,
        reason: reason.trim(),
      });
      onOpenChange(false);
      onSubmitted?.();
    } catch (err) {
      const body =
        err && typeof err === "object" && "code" in err
          ? parseLogbookError(err)
          : { code: "UNKNOWN", message: "Request failed", fieldErrors: [] };
      setError(body);
    } finally {
      setSubmitting(false);
    }
  };

  const labelClass = fieldTheme ? "text-zinc-300" : undefined;
  const inputClass = fieldTheme ? "border-zinc-700 bg-zinc-900" : undefined;

  return (
    <Dialog open={open} onOpenChange={onOpenChange}>
      <DialogContent className={fieldTheme ? "border-zinc-700 bg-zinc-900 text-zinc-100" : undefined}>
        <DialogHeader>
          <DialogTitle>Request correction</DialogTitle>
          <DialogDescription>Propose a change for admin approval. Readings stay frozen until approved.</DialogDescription>
        </DialogHeader>
        {reading ? (
          <div className="space-y-3 text-sm">
            <p className={fieldTheme ? "text-zinc-400" : "text-muted-foreground"}>
              {reading.equipmentBusinessId} · {reading.parameterName}
            </p>
            <p className="font-mono text-cyan-400 tabular-nums slashed-zero">
              {reading.valueText}
              {reading.unit ? ` ${reading.unit}` : ""}
            </p>
            <fieldset className="space-y-2">
              <legend className={`text-compact ${fieldTheme ? "text-zinc-400" : "text-muted-foreground"}`}>Action</legend>
              <label className="flex items-center gap-2">
                <input
                  type="radio"
                  name="corr-action"
                  checked={action === "UPDATE"}
                  onChange={() => setAction("UPDATE")}
                />
                Update value
              </label>
              <label className="flex items-center gap-2">
                <input
                  type="radio"
                  name="corr-action"
                  checked={action === "DELETE"}
                  onChange={() => setAction("DELETE")}
                />
                Delete reading
              </label>
            </fieldset>
            {action === "UPDATE" ? (
              <div className="space-y-1">
                <LabelWithInfo
                  termId="logbook.correction-proposed"
                  htmlFor="proposed"
                  labelClassName={labelClass}
                  variant={fieldTheme ? "field" : "console"}
                >
                  Proposed value
                </LabelWithInfo>
                <Input
                  id="proposed"
                  value={proposed}
                  onChange={(e) => setProposed(e.target.value)}
                  className={inputClass}
                />
              </div>
            ) : null}
            <div className="space-y-1">
              <LabelWithInfo
                termId="logbook.correction-reason"
                htmlFor="reason"
                labelClassName={labelClass}
                variant={fieldTheme ? "field" : "console"}
              >
                Reason
              </LabelWithInfo>
              <Textarea
                id="reason"
                value={reason}
                onChange={(e) => setReason(e.target.value)}
                placeholder="Operator note"
                className={`min-h-20 ${inputClass ?? ""}`}
              />
            </div>
            {error ? <p className="text-sm text-rose-400">{error.message}</p> : null}
          </div>
        ) : null}
        <DialogFooter>
          <CommandButtonWithInfo termId="logbook.submit-correction">
            <Button type="button" disabled={!canSubmit} onClick={() => void submit()}>
              Submit request
            </Button>
          </CommandButtonWithInfo>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  );
}