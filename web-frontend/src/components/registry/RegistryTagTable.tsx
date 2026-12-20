"use client";

import { useState } from "react";
import { Badge } from "@/components/ui/badge";
import { StatusLedBadge } from "@/components/ui/status-led-badge";
import { CommandButtonWithInfo } from "@/components/help/CommandButtonWithInfo";
import { Button } from "@/components/ui/button";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogFooter,
  DialogHeader,
  DialogTitle,
} from "@/components/ui/dialog";
import { ColumnHeaderWithInfo } from "@/components/help/ColumnHeaderWithInfo";
import {
  Table,
  TableBody,
  TableCell,
  TableHead,
  TableHeader,
  TableRow,
} from "@/components/ui/table";
import { LifecycleBadge } from "@/components/onboarding/LifecycleBadge";
import { RegistryAddressCell } from "@/components/registry/RegistryAddressCell";
import { RegistryTagRowMenu } from "@/components/registry/RegistryTagRowMenu";
import { resolveEntityLabels, scopePairEmptyMessage } from "@/lib/entityLabels";
import type { TagDiagnostic, TagMapping } from "@/lib/types";

export function RegistryTagTable({
  tags,
  onEdit,
  onDelete,
  errorCode,
  errorMessage,
  emptyMessage,
  rowProbeHints,
}: {
  tags: TagMapping[];
  onEdit?: (tag: TagMapping) => void;
  onDelete?: (tag: TagMapping) => Promise<boolean>;
  errorCode?: string | null;
  errorMessage?: string | null;
  emptyMessage?: string;
  rowProbeHints?: Record<string, TagDiagnostic>;
}) {
  const [pending, setPending] = useState<TagMapping | null>(null);
  const [busy, setBusy] = useState(false);
  const resolvedEmptyMessage =
    emptyMessage ?? scopePairEmptyMessage(resolveEntityLabels(null));

  const confirmDelete = async () => {
    if (!pending || busy) {
      return;
    }
    setBusy(true);
    const removed = onDelete ? await onDelete(pending) : false;
    setBusy(false);
    if (removed) {
      setPending(null);
    }
  };

  return (
    <Card>
      <CardHeader>
        <CardTitle>Tag mappings</CardTitle>
      </CardHeader>
      <CardContent className="p-0">
        {errorCode ? (
          <div className="border-b border-rose-500/30 bg-rose-500/10 px-4 py-3 text-sm text-rose-300">
            <span className="mono font-mono tabular-nums">{errorCode}</span>
            {errorMessage ? ` · ${errorMessage}` : null}
          </div>
        ) : null}
        <Table>
          <TableHeader>
            <TableRow>
              <TableHead>Tag</TableHead>
              <TableHead className="w-[6.5rem]">
                <ColumnHeaderWithInfo termId="registry.status-column">Status</ColumnHeaderWithInfo>
              </TableHead>
              <TableHead>
                <ColumnHeaderWithInfo termId="registry.protocol">Protocol</ColumnHeaderWithInfo>
              </TableHead>
              <TableHead>
                <ColumnHeaderWithInfo termId="registry.external-address">Address</ColumnHeaderWithInfo>
              </TableHead>
              <TableHead>
                <ColumnHeaderWithInfo termId="registry.bounds">Bounds</ColumnHeaderWithInfo>
              </TableHead>
              <TableHead>
                <ColumnHeaderWithInfo termId="registry.deadband">Deadband</ColumnHeaderWithInfo>
              </TableHead>
              <TableHead>
                <ColumnHeaderWithInfo termId="registry.writable">Writable</ColumnHeaderWithInfo>
              </TableHead>
              <TableHead className="w-[5.5rem]" />
            </TableRow>
          </TableHeader>
          <TableBody>
            {tags.length === 0 ? (
              <TableRow>
                <TableCell colSpan={8} className="py-8 text-center text-muted-foreground">
                  {resolvedEmptyMessage}
                </TableCell>
              </TableRow>
            ) : (
              tags.map((tag) => {
                const probeHint = rowProbeHints?.[tag.tagCode.trim()];
                return (
                <TableRow key={tag.id}>
                  <TableCell>
                    <div className="flex flex-col gap-0.5">
                      <span className="mono font-mono text-sm tabular-nums text-foreground">
                        {tag.tagCode}
                      </span>
                      <span className="text-sm text-muted-foreground">{tag.description}</span>
                      {tag.critical ? (
                        <Badge variant="rose" className="w-fit">
                          Critical
                        </Badge>
                      ) : null}
                      {probeHint && probeHint.quality !== "GOOD" ? (
                        <span className="text-xs text-amber-300">
                          Probe {probeHint.quality}
                          {probeHint.error ? ` · ${probeHint.error}` : ""}
                        </span>
                      ) : null}
                    </div>
                  </TableCell>
                  <TableCell className="align-middle">
                    <LifecycleBadge lifecycle={tag.lifecycle} />
                  </TableCell>
                  <TableCell className="mono font-mono text-secondary-foreground">
                    {tag.protocol}
                  </TableCell>
                  <TableCell className="whitespace-nowrap">
                    <RegistryAddressCell address={tag.externalAddress} />
                  </TableCell>
                  <TableCell className="mono font-mono tabular-nums text-secondary-foreground">
                    {tag.minValue ?? "—"} … {tag.maxValue ?? "—"}
                  </TableCell>
                  <TableCell className="mono font-mono tabular-nums text-secondary-foreground">
                    {tag.deadband}
                  </TableCell>
                  <TableCell>
                    {tag.writable ? (
                      <StatusLedBadge tone="good">writable</StatusLedBadge>
                    ) : (
                      <Badge variant="slate">read-only</Badge>
                    )}
                  </TableCell>
                  <TableCell>
                    {onEdit && onDelete ? (
                      <div className="flex justify-end gap-1">
                        <Button size="sm" variant="secondary" onClick={() => onEdit(tag)}>
                          Edit
                        </Button>
                        <RegistryTagRowMenu onDelete={() => setPending(tag)} />
                      </div>
                    ) : (
                      <span className="text-muted-foreground">—</span>
                    )}
                  </TableCell>
                </TableRow>
              );
              })
            )}
          </TableBody>
        </Table>
      </CardContent>
      <Dialog
        open={pending != null}
        onOpenChange={(open) => {
          if (!open && !busy) {
            setPending(null);
          }
        }}
      >
        <DialogContent>
          <DialogHeader>
            <DialogTitle>Delete tag</DialogTitle>
            <DialogDescription>
              Remove{" "}
              <span className="mono font-mono tabular-nums text-foreground">
                {pending?.tagCode}
              </span>{" "}
              from the registry. Stored history and the command audit log stay.
            </DialogDescription>
          </DialogHeader>
          <DialogFooter>
            <Button
              variant="secondary"
              disabled={busy}
              onClick={() => setPending(null)}
            >
              Cancel
            </Button>
            <CommandButtonWithInfo termId="registry.delete-tag">
              <Button variant="danger" disabled={busy} onClick={() => void confirmDelete()}>
                {busy ? "Deleting…" : "Delete"}
              </Button>
            </CommandButtonWithInfo>
          </DialogFooter>
        </DialogContent>
      </Dialog>
    </Card>
  );
}