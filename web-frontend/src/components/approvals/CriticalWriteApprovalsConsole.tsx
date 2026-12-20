"use client";

import { useCallback, useEffect, useMemo, useState } from "react";
import { CatalogNotice } from "@/components/CatalogNotice";
import {
  ConsoleHeader,
  ConsoleHeaderFallback,
} from "@/components/ConsoleHeader";
import { ConsolePageTitle } from "@/components/ConsolePageTitle";
import { PageTitleWithInfo } from "@/components/help/PageTitleWithInfo";
import { ColumnHeaderWithInfo } from "@/components/help/ColumnHeaderWithInfo";
import { CommandButtonWithInfo } from "@/components/help/CommandButtonWithInfo";
import { InfoDisclosure } from "@/components/help/InfoDisclosure";
import { LabelWithInfo } from "@/components/help/LabelWithInfo";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogFooter,
  DialogHeader,
  DialogTitle,
} from "@/components/ui/dialog";
import {
  Table,
  TableBody,
  TableCell,
  TableHead,
  TableHeader,
  TableRow,
} from "@/components/ui/table";
import { Badge } from "@/components/ui/badge";
import { useAuth } from "@/components/AuthProvider";
import { useSiteLineSelection } from "@/hooks/useSiteLineSelection";
import { canApproveCriticalWrites } from "@/lib/authPolicy";
import { consoleMountState } from "@/lib/catalogSelection";
import {
  approveCriticalWrite,
  fetchCriticalWriteApprovals,
  patchCriticalWriteRow,
  rejectCriticalWrite,
} from "@/lib/criticalApprovals";
import { resolveEntityLabels } from "@/lib/entityLabels";
import { subscribeTelemetryStream } from "@/lib/telemetryStreamHub";
import type { CriticalWriteSummary } from "@/lib/types";

const PAGE_SIZE = 50;

function formatInstant(value: string | null): string {
  if (!value) return "—";
  try {
    return new Date(value).toLocaleString();
  } catch {
    return value;
  }
}

function statusBadge(status: string) {
  if (status === "PENDING") {
    return <Badge variant="amber">PENDING</Badge>;
  }
  if (status === "APPROVED") {
    return <Badge variant="slate">APPROVED</Badge>;
  }
  if (status.startsWith("REJECTED")) {
    return <Badge variant="rose">{status}</Badge>;
  }
  if (status === "EXPIRED") {
    return <Badge variant="slate">EXPIRED</Badge>;
  }
  return <Badge variant="slate">{status}</Badge>;
}

export function CriticalWriteApprovalsConsole() {
  const { state: authState } = useAuth();
  const actorId = authState.status === "authenticated" ? authState.user.actorId : "";
  const role = authState.status === "authenticated" ? authState.user.role : null;
  const canApprove = canApproveCriticalWrites(role);

  const {
    selection,
    catalog,
    replaceSelection,
    catalogLoading,
    catalogError,
    hasValidLineSelection,
    refreshCatalog,
  } = useSiteLineSelection();

  const [rows, setRows] = useState<CriticalWriteSummary[]>([]);
  const [loading, setLoading] = useState(false);
  const [errorCode, setErrorCode] = useState<string | null>(null);
  const [approveTarget, setApproveTarget] = useState<CriticalWriteSummary | null>(null);
  const [rejectTarget, setRejectTarget] = useState<CriticalWriteSummary | null>(null);
  const [rejectReason, setRejectReason] = useState("");
  const [busy, setBusy] = useState(false);
  const [actionError, setActionError] = useState<string | null>(null);

  const entityLabels = resolveEntityLabels(selection.site);
  const mountState = consoleMountState({
    catalogLoading,
    catalogError,
    hasValidLineSelection,
  });

  const reload = useCallback(
    async (silent = false) => {
      if (!hasValidLineSelection) {
        setRows([]);
        return;
      }
      if (!silent) setLoading(true);
      setErrorCode(null);
      const result = await fetchCriticalWriteApprovals({
        siteId: selection.siteId,
        lineId: selection.lineId,
        page: 0,
        size: PAGE_SIZE,
      });
      if (!silent) setLoading(false);
      if (result.ok) {
        setRows(result.page.items);
        return;
      }
      setErrorCode(result.error.code);
      setRows([]);
    },
    [hasValidLineSelection, selection.lineId, selection.siteId],
  );

  useEffect(() => {
    void reload();
  }, [reload]);

  useEffect(() => {
    if (!hasValidLineSelection) return;
    return subscribeTelemetryStream({
      onCriticalWrite: (event) => {
        if (event.siteId !== selection.siteId || event.lineId !== selection.lineId) {
          return;
        }
        setRows((current) => {
          const patched = patchCriticalWriteRow(current, event);
          if (patched) return patched;
          void reload(true);
          return current;
        });
      },
    });
  }, [hasValidLineSelection, reload, selection.lineId, selection.siteId]);

  const onApprove = async () => {
    if (!approveTarget || busy) return;
    setBusy(true);
    setActionError(null);
    const result = await approveCriticalWrite(approveTarget.id);
    setBusy(false);
    if (!result.ok) {
      setActionError(result.error.message);
      return;
    }
    setApproveTarget(null);
    void reload(true);
  };

  const onReject = async () => {
    if (!rejectTarget || busy || !rejectReason.trim()) return;
    setBusy(true);
    setActionError(null);
    const result = await rejectCriticalWrite(rejectTarget.id, rejectReason.trim());
    setBusy(false);
    if (!result.ok) {
      setActionError(result.error.message);
      return;
    }
    setRejectTarget(null);
    setRejectReason("");
    void reload(true);
  };

  const pendingCount = useMemo(() => rows.filter((r) => r.status === "PENDING").length, [rows]);

  return (
    <>
      <ConsoleHeader
        catalog={catalog}
        siteId={selection.siteId}
        lineId={selection.lineId}
        onSiteChange={(siteId) => replaceSelection(siteId, selection.lineId)}
        onLineChange={(lineId) => replaceSelection(selection.siteId, lineId)}
      />
      {mountState !== "body" ? (
        <CatalogNotice
          catalogLoading={catalogLoading}
          catalogError={catalogError}
          hasValidLineSelection={hasValidLineSelection}
          siteId={selection.siteId}
          entityLabels={entityLabels}
          onRetry={refreshCatalog}
        />
      ) : null}
      {mountState !== "body" ? null : (
        <>
      <PageTitleWithInfo termId="approvals.page.title">
        <ConsolePageTitle>Write Approvals</ConsolePageTitle>
      </PageTitleWithInfo>
      <p className="flex flex-wrap items-center gap-1 text-sm text-muted-foreground">
        <span>
          {pendingCount} pending critical write{pendingCount === 1 ? "" : "s"} for{" "}
          {entityLabels.siteLabel} {selection.siteId} / {entityLabels.lineLabel}{" "}
          {selection.lineId}.
        </span>
        <InfoDisclosure
          termIds={["approvals.maker-checker", "write.pending-approval"]}
          className="h-6 w-6 shrink-0"
        />
      </p>
      {errorCode ? (
        <div className="rounded-md border border-rose-500/40 bg-rose-500/10 px-3 py-2 text-sm text-rose-200">
          {errorCode}
        </div>
      ) : null}
      {actionError ? (
        <div className="rounded-md border border-rose-500/40 bg-rose-500/10 px-3 py-2 text-sm text-rose-200">
          {actionError}
        </div>
      ) : null}
      <Table>
        <TableHeader>
          <TableRow>
            <TableHead>Tag</TableHead>
            <TableHead>Values</TableHead>
            <TableHead>Bounds</TableHead>
            <TableHead>Requester</TableHead>
            <TableHead>Reason</TableHead>
            <TableHead>Requested</TableHead>
            <TableHead>
              <ColumnHeaderWithInfo termId="write.pending-approval">Status</ColumnHeaderWithInfo>
            </TableHead>
            <TableHead className="w-[8rem]">
              <ColumnHeaderWithInfo
                termIds={["approvals.approve-dispatch", "approvals.reject-write"]}
              >
                Actions
              </ColumnHeaderWithInfo>
            </TableHead>
          </TableRow>
        </TableHeader>
        <TableBody>
          {rows.length === 0 ? (
            <TableRow>
              <TableCell colSpan={8} className="py-8 text-center text-muted-foreground">
                {loading ? "Loading…" : "No approval requests."}
              </TableCell>
            </TableRow>
          ) : (
            rows.map((row) => {
              const selfReview = row.requestedBy === actorId;
              const showActions = canApprove && row.status === "PENDING";
              return (
                <TableRow key={row.id}>
                  <TableCell className="mono font-mono text-sm">{row.tagCode}</TableCell>
                  <TableCell className="mono font-mono tabular-nums text-sm">
                    {row.previousValue ?? "—"} →{" "}
                    <span className="text-cyan-400">{row.requestedValue}</span>
                  </TableCell>
                  <TableCell className="mono font-mono tabular-nums text-sm text-muted-foreground">
                    {row.minValue ?? "—"} … {row.maxValue ?? "—"}
                  </TableCell>
                  <TableCell className="mono font-mono text-sm">{row.requestedBy}</TableCell>
                  <TableCell className="max-w-[14rem] truncate text-sm">{row.reason}</TableCell>
                  <TableCell className="text-sm">{formatInstant(row.requestedAt)}</TableCell>
                  <TableCell>{statusBadge(row.status)}</TableCell>
                  <TableCell>
                    {showActions ? (
                      <div className="flex flex-col gap-1">
                        <CommandButtonWithInfo
                          termId="approvals.approve-dispatch"
                          suppressAdjacentIcon
                          showDisclosure={false}
                        >
                          <Button
                            type="button"
                            size="sm"
                            disabled={selfReview || busy}
                            title={
                              selfReview
                                ? "Another supervisor or admin must review this request."
                                : undefined
                            }
                            onClick={() => {
                              setActionError(null);
                              setApproveTarget(row);
                            }}
                          >
                            Approve
                          </Button>
                        </CommandButtonWithInfo>
                        <CommandButtonWithInfo
                          termId="approvals.reject-write"
                          suppressAdjacentIcon
                          showDisclosure={false}
                        >
                          <Button
                            type="button"
                            size="sm"
                            variant="secondary"
                            disabled={selfReview || busy}
                            onClick={() => {
                              setActionError(null);
                              setRejectReason("");
                              setRejectTarget(row);
                            }}
                          >
                            Reject
                          </Button>
                        </CommandButtonWithInfo>
                      </div>
                    ) : null}
                  </TableCell>
                </TableRow>
              );
            })
          )}
        </TableBody>
      </Table>

      <Dialog open={approveTarget != null} onOpenChange={(open) => !open && setApproveTarget(null)}>
        <DialogContent>
          <DialogHeader>
            <DialogTitle>Approve critical write</DialogTitle>
            <DialogDescription>
              Confirm dispatch of{" "}
              <span className="mono font-mono text-foreground">
                {approveTarget?.requestedValue}
              </span>{" "}
              to <span className="mono font-mono">{approveTarget?.tagCode}</span>.
            </DialogDescription>
          </DialogHeader>
          <DialogFooter>
            <Button variant="secondary" onClick={() => setApproveTarget(null)}>
              Cancel
            </Button>
            <CommandButtonWithInfo termId="approvals.approve-dispatch">
              <Button onClick={() => void onApprove()} disabled={busy}>
                Approve &amp; dispatch
              </Button>
            </CommandButtonWithInfo>
          </DialogFooter>
        </DialogContent>
      </Dialog>

      <Dialog open={rejectTarget != null} onOpenChange={(open) => !open && setRejectTarget(null)}>
        <DialogContent>
          <DialogHeader>
            <DialogTitle>Reject critical write</DialogTitle>
            <DialogDescription>
              Provide a logbook reason for rejecting {rejectTarget?.tagCode}.
            </DialogDescription>
          </DialogHeader>
          <div className="flex flex-col gap-1.5">
            <LabelWithInfo termId="write.logbook-reason" htmlFor="reject-reason">
              Reason
            </LabelWithInfo>
            <Input
              id="reject-reason"
              value={rejectReason}
              onChange={(e) => setRejectReason(e.target.value)}
              disabled={busy}
            />
          </div>
          <DialogFooter>
            <Button variant="secondary" onClick={() => setRejectTarget(null)}>
              Cancel
            </Button>
            <CommandButtonWithInfo termId="approvals.reject-write">
              <Button
                onClick={() => void onReject()}
                disabled={busy || !rejectReason.trim()}
              >
                Reject
              </Button>
            </CommandButtonWithInfo>
          </DialogFooter>
        </DialogContent>
      </Dialog>
        </>
      )}
    </>
  );
}

export function CriticalWriteApprovalsConsoleFallback() {
  return (
    <>
      <ConsoleHeaderFallback />
      <PageTitleWithInfo termId="approvals.page.title">
        <ConsolePageTitle>Write Approvals</ConsolePageTitle>
      </PageTitleWithInfo>
    </>
  );
}