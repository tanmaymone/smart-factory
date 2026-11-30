"use client";

import { useState, type ReactNode } from "react";
import { CommandStatusPill } from "@/components/audit/CommandStatusPill";
import { Button } from "@/components/ui/button";
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogHeader,
  DialogTitle,
} from "@/components/ui/dialog";
import { formatCommandValueLine } from "@/lib/auditUi";
import { formatTimestamp } from "@/lib/format";
import type { CommandAuditResponse } from "@/lib/types";

export function AuditEntryDetailDialog({
  row,
  open,
  onOpenChange,
}: {
  row: CommandAuditResponse | null;
  open: boolean;
  onOpenChange: (open: boolean) => void;
}) {
  const [copied, setCopied] = useState(false);

  if (!row) {
    return null;
  }

  const copyCommandId = async () => {
    try {
      await navigator.clipboard.writeText(row.commandId);
      setCopied(true);
      window.setTimeout(() => setCopied(false), 2000);
    } catch {
      setCopied(false);
    }
  };

  return (
    <Dialog open={open} onOpenChange={onOpenChange}>
      <DialogContent className="max-h-[min(90vh,40rem)] overflow-y-auto sm:max-w-lg">
        <DialogHeader>
          <DialogTitle className="font-mono tabular-nums">{row.tagCode}</DialogTitle>
          <DialogDescription>
            {row.siteId}/{row.lineId} · {formatTimestamp(row.createdAt)}
          </DialogDescription>
        </DialogHeader>
        <div className="flex flex-col gap-4 text-sm">
          <DetailField label="Status">
            <CommandStatusPill status={row.status} />
          </DetailField>
          <DetailField label="Value">
            <span className="font-mono tabular-nums text-cyan-300">
              {formatCommandValueLine(
                row.previousValue,
                row.requestedValue,
                row.appliedValue,
              )}
            </span>
          </DetailField>
          <DetailField label="Operator reason">
            <p className="whitespace-pre-wrap text-foreground">{row.reason}</p>
          </DetailField>
          {row.rejectionReason ? (
            <DetailField label="Rejection">
              <p className="whitespace-pre-wrap text-rose-300">{row.rejectionReason}</p>
            </DetailField>
          ) : null}
          <DetailField label="Actor">{row.requestedBy}</DetailField>
          {row.ackedAt ? (
            <DetailField label="ACK time">
              <span className="font-mono tabular-nums text-secondary-foreground">
                {formatTimestamp(row.ackedAt)}
              </span>
            </DetailField>
          ) : null}
          <DetailField label="Command ID">
            <div className="flex flex-wrap items-center gap-2">
              <code className="break-all font-mono text-xs tabular-nums text-secondary-foreground">
                {row.commandId}
              </code>
              <Button type="button" variant="secondary" size="sm" onClick={() => void copyCommandId()}>
                {copied ? "Copied" : "Copy"}
              </Button>
            </div>
          </DetailField>
        </div>
      </DialogContent>
    </Dialog>
  );
}

function DetailField({
  label,
  children,
}: {
  label: string;
  children: ReactNode;
}) {
  return (
    <div className="flex flex-col gap-1.5">
      <span className="text-compact font-medium uppercase tracking-wide text-muted-foreground">
        {label}
      </span>
      {children}
    </div>
  );
}