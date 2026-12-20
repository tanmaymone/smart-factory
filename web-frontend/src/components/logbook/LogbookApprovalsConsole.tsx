"use client";

import { useCallback, useEffect, useState } from "react";
import {
  ConsoleHeader,
  ConsoleHeaderFallback,
} from "@/components/ConsoleHeader";
import { ConsolePageTitle } from "@/components/ConsolePageTitle";
import { PageTitleWithInfo } from "@/components/help/PageTitleWithInfo";
import { LogbookApprovalQueueCard } from "@/components/logbook/LogbookApprovalQueueCard";
import { LogbookConsoleNav } from "@/components/logbook/LogbookConsoleNav";
import { Button } from "@/components/ui/button";
import { useRegistryCatalogSelection } from "@/hooks/useRegistryCatalogSelection";
import { useAuth } from "@/components/AuthProvider";
import { canApproveLogbookCorrection } from "@/lib/authPolicy";
import { fetchAdminCorrectionRequests } from "@/lib/logbookApi";
import type { CorrectionRequestItem, CorrectionRequestStatus } from "@/lib/logbookTypes";
import { logbookAllSitesLabel, logbookSiteScopedLabel, resolveEntityLabels } from "@/lib/entityLabels";

const STATUSES: CorrectionRequestStatus[] = ["PENDING", "APPROVED", "REJECTED"];

export function LogbookApprovalsConsole() {
  const { selection, catalog, catalogLoading, replaceSelection } = useRegistryCatalogSelection();
  const { state } = useAuth();
  const role = state.status === "authenticated" ? state.user.role : null;
  const actorId = state.status === "authenticated" ? state.user.actorId : "";
  const allowed = canApproveLogbookCorrection(role);
  const entityLabels = resolveEntityLabels(selection.site);
  const [status, setStatus] = useState<CorrectionRequestStatus>("PENDING");
  const [scoped, setScoped] = useState(true);
  const [page, setPage] = useState(0);
  const [items, setItems] = useState<CorrectionRequestItem[]>([]);
  const [totalPages, setTotalPages] = useState(0);

  const reload = useCallback(() => {
    if (!allowed) return;
    void fetchAdminCorrectionRequests({
      status: status ?? undefined,
      siteId: scoped ? selection.siteId : undefined,
      lineId: scoped && selection.lineId ? selection.lineId : undefined,
      page,
      size: 25,
    })
      .then((res) => {
        setItems(res.items);
        setTotalPages(res.totalPages);
      })
      .catch(() => setItems([]));
  }, [allowed, page, scoped, selection.lineId, selection.siteId, status]);

  useEffect(() => {
    const controller = new AbortController();
    if (!allowed) return undefined;
    void fetchAdminCorrectionRequests(
      {
        status: status ?? undefined,
        siteId: scoped ? selection.siteId : undefined,
        lineId: scoped && selection.lineId ? selection.lineId : undefined,
        page,
        size: 25,
      },
      controller.signal,
    )
      .then((res) => {
        setItems(res.items);
        setTotalPages(res.totalPages);
      })
      .catch(() => setItems([]));
    return () => controller.abort();
  }, [allowed, page, scoped, selection.lineId, selection.siteId, status]);

  if (!allowed) {
    return (
      <div className="rounded-md border border-border bg-card p-6 text-sm text-muted-foreground">
        Admin access required for correction approvals.
      </div>
    );
  }

  return (
    <div className="flex flex-col gap-4">
      {catalogLoading ? (
        <ConsoleHeaderFallback />
      ) : (
        <ConsoleHeader
          catalog={catalog}
          siteId={selection.siteId}
          lineId={selection.lineId}
          onSiteChange={(siteId) => replaceSelection(siteId, selection.lineId)}
          onLineChange={(lineId) => replaceSelection(selection.siteId, lineId)}
          showStream={false}
        />
      )}
      <PageTitleWithInfo termId="logbook.admin-only">
        <ConsolePageTitle>Correction approvals</ConsolePageTitle>
      </PageTitleWithInfo>
      <LogbookConsoleNav />
      <div className="flex flex-wrap gap-2">
        {STATUSES.map((s) => (
          <Button
            key={s}
            size="sm"
            variant={status === s ? "default" : "secondary"}
            onClick={() => {
              setStatus(s);
              setPage(0);
            }}
          >
            {s}
          </Button>
        ))}
        <Button size="sm" variant={scoped ? "default" : "secondary"} onClick={() => setScoped((v) => !v)}>
          {scoped ? logbookSiteScopedLabel(entityLabels) : logbookAllSitesLabel(entityLabels)}
        </Button>
      </div>
      <ul className="flex flex-col gap-3">
        {items.map((row) => (
          <LogbookApprovalQueueCard
            key={row.id}
            row={row}
            currentActorId={actorId}
            onReviewed={reload}
          />
        ))}
      </ul>
      <div className="flex justify-end gap-2">
        <Button variant="secondary" size="sm" disabled={page <= 0} onClick={() => setPage((p) => p - 1)}>
          Previous
        </Button>
        <Button variant="secondary" size="sm" disabled={page + 1 >= totalPages} onClick={() => setPage((p) => p + 1)}>
          Next
        </Button>
      </div>
    </div>
  );
}