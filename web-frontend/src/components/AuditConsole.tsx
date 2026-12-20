"use client";

import { useCallback, useEffect, useMemo, useRef, useState } from "react";
import { useRouter, useSearchParams } from "next/navigation";
import { AuditEntryDetailDialog } from "@/components/audit/AuditEntryDetailDialog";
import { AuditFilters } from "@/components/audit/AuditFilters";
import { AuditLogTable } from "@/components/audit/AuditLogTable";
import {
  ConsoleHeader,
  ConsoleHeaderFallback,
} from "@/components/ConsoleHeader";
import { ConsolePageTitle } from "@/components/ConsolePageTitle";
import { PageTitleWithInfo } from "@/components/help/PageTitleWithInfo";
import { Button } from "@/components/ui/button";
import {
  type AuditDatePreset,
  auditHasNextPage,
  auditHasPreviousPage,
  auditPaginationLabel,
  defaultAuditFilters,
  resolveAuditDateRange,
} from "@/lib/auditUi";
import {
  fetchCommandAudit,
  isCommandStatus,
  nextAuditPageOnFilterChange,
  patchAuditRow,
  type AuditQuery,
} from "@/lib/commands";
import { CatalogNotice } from "@/components/CatalogNotice";
import { useSiteLineSelection } from "@/hooks/useSiteLineSelection";
import { resolveEntityLabels } from "@/lib/entityLabels";
import { consoleMountState } from "@/lib/catalogSelection";
import { subscribeTelemetryStream } from "@/lib/telemetryStreamHub";
import type { CommandAuditResponse } from "@/lib/types";
import { useAuth } from "@/components/AuthProvider";
import { canAdminLogbook } from "@/lib/authPolicy";
import { LogbookAuditFeedPanel } from "@/components/logbook/LogbookAuditFeedPanel";
import { cn } from "@/lib/utils";

const PAGE_SIZE = 50;

type AuditTab = "commands" | "logbook";

export function AuditConsole() {
  const router = useRouter();
  const urlSearchParams = useSearchParams();
  const { state } = useAuth();
  const authReady = state.status !== "loading";
  const role = state.status === "authenticated" ? state.user.role : null;
  const showLogbookTab = authReady && canAdminLogbook(role);
  const [tab, setTab] = useState<AuditTab>("commands");
  const tabHydratedRef = useRef(false);
  const [commandsRefetchNonce, setCommandsRefetchNonce] = useState(0);
  const {
    selection,
    catalog,
    replaceSelection,
    catalogLoading,
    catalogError,
    hasValidLineSelection,
    refreshCatalog,
  } = useSiteLineSelection();
  const defaults = defaultAuditFilters();
  const [tagCode, setTagCode] = useState(defaults.tagCode);
  const [statusFilter, setStatusFilter] = useState(defaults.status);
  const [originType, setOriginType] = useState(defaults.originType);
  const [actor, setActor] = useState(defaults.actor);
  const [datePreset, setDatePreset] = useState<AuditDatePreset>(defaults.datePreset);
  const [customFrom, setCustomFrom] = useState(defaults.customFrom);
  const [customTo, setCustomTo] = useState(defaults.customTo);
  const [page, setPage] = useState(0);
  const [rows, setRows] = useState<CommandAuditResponse[]>([]);
  const [totalElements, setTotalElements] = useState(0);
  const [totalPages, setTotalPages] = useState(0);
  const [errorCode, setErrorCode] = useState<string | null>(null);
  const [errorMessage, setErrorMessage] = useState<string | null>(null);
  const [selectedRow, setSelectedRow] = useState<CommandAuditResponse | null>(null);
  const [detailOpen, setDetailOpen] = useState(false);
  const entityLabels = resolveEntityLabels(selection.site);
  const [loading, setLoading] = useState(false);

  const dateRange = useMemo(
    () => resolveAuditDateRange(datePreset, new Date(), customFrom, customTo),
    [datePreset, customFrom, customTo],
  );

  const filterSummary = useMemo(
    () => ({
      tagCode,
      status: statusFilter,
      originType,
      actor,
      datePreset,
      customFrom,
      customTo,
    }),
    [tagCode, statusFilter, actor, datePreset, customFrom, customTo],
  );

  useEffect(() => {
    if (!authReady) return;
    const requested = urlSearchParams.get("tab");
    if (requested === "logbook" && showLogbookTab) {
      setTab("logbook");
    } else if (requested === "logbook" && !showLogbookTab) {
      setTab("commands");
    } else if (requested === "commands") {
      setTab("commands");
    }
    tabHydratedRef.current = true;
  }, [authReady, urlSearchParams, showLogbookTab]);

  const syncTabInUrl = useCallback(
    (next: AuditTab) => {
      const params = new URLSearchParams(urlSearchParams.toString());
      if (next === "logbook") {
        params.set("tab", "logbook");
      } else {
        params.delete("tab");
      }
      const qs = params.toString();
      router.replace(qs ? `/audit?${qs}` : "/audit", { scroll: false });
    },
    [router, urlSearchParams],
  );

  const selectTab = useCallback(
    (next: AuditTab) => {
      if (next === "logbook" && !showLogbookTab) {
        return;
      }
      if (tab === "logbook" && next === "commands") {
        setCommandsRefetchNonce((n) => n + 1);
      }
      setTab(next);
      if (authReady && tabHydratedRef.current) {
        syncTabInUrl(next);
      }
    },
    [authReady, showLogbookTab, syncTabInUrl, tab],
  );

  const buildQuery = (pageIndex: number): AuditQuery => ({
    siteId: selection.siteId,
    lineId: selection.lineId,
    tagCode: tagCode.trim() || undefined,
    status: statusFilter || undefined,
    originType: originType || undefined,
    requestedBy: actor.trim() || undefined,
    createdFrom: dateRange.createdFrom,
    createdTo: dateRange.createdTo,
    page: pageIndex,
    size: PAGE_SIZE,
  });

  useEffect(() => {
    if (tab !== "commands" || catalogLoading || catalogError || !hasValidLineSelection) return;
    const query = buildQuery(page);
    const controller = new AbortController();
    setLoading(true);
    void fetchCommandAudit(query, controller.signal)
      .then((data) => {
        setRows(data.items);
        setTotalElements(data.totalElements);
        setTotalPages(data.totalPages);
        setErrorCode(null);
        setErrorMessage(null);
      })
      .catch((error: unknown) => {
        if (controller.signal.aborted) {
          return;
        }
        const err = error as { code?: string; message?: string };
        setRows([]);
        setTotalElements(0);
        setTotalPages(0);
        setErrorCode(err.code ?? "AUDIT_FETCH_FAILED");
        setErrorMessage(err.message ?? "Failed to load audit log");
      })
      .finally(() => {
        if (!controller.signal.aborted) {
          setLoading(false);
        }
      });
    return () => controller.abort();
    // eslint-disable-next-line react-hooks/exhaustive-deps -- buildQuery captures filter state
  }, [
    selection.siteId,
    selection.lineId,
    tagCode,
    statusFilter,
    originType,
    actor,
    datePreset,
    customFrom,
    customTo,
    dateRange.createdFrom,
    dateRange.createdTo,
    page,
    catalogLoading,
    catalogError,
    hasValidLineSelection,
    tab,
    commandsRefetchNonce,
  ]);

  useEffect(() => {
    if (tab !== "commands" || catalogLoading || catalogError || !hasValidLineSelection) return;
    return subscribeTelemetryStream({
      onCommand: (event) => {
        if (!isCommandStatus(event.status)) {
          return;
        }
        setRows((prev) => patchAuditRow(prev, event, statusFilter || null));
      },
    });
  }, [selection.siteId, selection.lineId, statusFilter, catalogLoading, catalogError, hasValidLineSelection, tab]);

  const applyFilters = (next: {
    tagCode?: string;
    status?: string;
    originType?: string;
    actor?: string;
    datePreset?: AuditDatePreset;
    customFrom?: string;
    customTo?: string;
  }) => {
    const nextTag = next.tagCode ?? tagCode;
    const nextStatus = next.status ?? statusFilter;
    const nextOrigin = next.originType ?? originType;
    const nextActor = next.actor ?? actor;
    const nextPreset = next.datePreset ?? datePreset;
    const nextCustomFrom = next.customFrom ?? customFrom;
    const nextCustomTo = next.customTo ?? customTo;
    const nextRange = resolveAuditDateRange(
      nextPreset,
      new Date(),
      nextCustomFrom,
      nextCustomTo,
    );
    const nextPage = nextAuditPageOnFilterChange(buildQuery(page), {
      ...buildQuery(page),
      tagCode: nextTag.trim() || undefined,
      status: nextStatus || undefined,
      originType: nextOrigin || undefined,
      requestedBy: nextActor.trim() || undefined,
      createdFrom: nextRange.createdFrom,
      createdTo: nextRange.createdTo,
    });
    setTagCode(nextTag);
    setStatusFilter(nextStatus);
    setOriginType(nextOrigin);
    setActor(nextActor);
    setDatePreset(nextPreset);
    setCustomFrom(nextCustomFrom);
    setCustomTo(nextCustomTo);
    setPage(nextPage);
  };

  const resetFilters = () => {
    const fresh = defaultAuditFilters();
    setTagCode(fresh.tagCode);
    setStatusFilter(fresh.status);
    setOriginType(fresh.originType);
    setActor(fresh.actor);
    setDatePreset(fresh.datePreset);
    setCustomFrom(fresh.customFrom);
    setCustomTo(fresh.customTo);
    setPage(0);
  };

  const paginationLabel = auditPaginationLabel({ page, totalPages, totalElements });

  return (
    <div className="flex flex-col gap-4">
      <ConsoleHeader
        catalog={catalog}
        siteId={selection.siteId}
        lineId={selection.lineId}
        onSiteChange={(siteId) => {
          setPage(0);
          replaceSelection(siteId, selection.lineId);
        }}
        onLineChange={(lineId) => {
          setPage(0);
          replaceSelection(selection.siteId, lineId);
        }}
      />
      <PageTitleWithInfo termId="audit.page.title">
        <ConsolePageTitle aside={loading && tab === "commands" ? "Loading…" : undefined}>
          Command Audit Logbook
        </ConsolePageTitle>
      </PageTitleWithInfo>
      {showLogbookTab ? (
        <nav className="flex gap-2 border-b border-border pb-3">
          <button
            type="button"
            className={cn(
              "rounded-md border px-3 py-1.5 text-sm font-medium",
              tab === "commands"
                ? "border-border-emphasis bg-muted text-foreground"
                : "border-transparent text-muted-foreground",
            )}
            onClick={() => selectTab("commands")}
          >
            Commands
          </button>
          <button
            type="button"
            className={cn(
              "rounded-md border px-3 py-1.5 text-sm font-medium",
              tab === "logbook"
                ? "border-border-emphasis bg-muted text-foreground"
                : "border-transparent text-muted-foreground",
            )}
            onClick={() => selectTab("logbook")}
          >
            Round logbook
          </button>
        </nav>
      ) : null}
      <CatalogNotice
        catalogLoading={catalogLoading}
        catalogError={catalogError}
        hasValidLineSelection={hasValidLineSelection}
        siteId={selection.siteId}
        entityLabels={entityLabels}
        onRetry={() => void refreshCatalog()}
      />
      {tab === "logbook" && showLogbookTab && authReady ? (
        <LogbookAuditFeedPanel
          siteId={selection.siteId}
          lineId={selection.lineId}
          enabled={consoleMountState({ catalogLoading, catalogError, hasValidLineSelection }) === "body"}
        />
      ) : null}
      {tab === "commands" && consoleMountState({ catalogLoading, catalogError, hasValidLineSelection }) === "body" ? (
      <>
      <AuditFilters
        tagCode={tagCode}
        status={statusFilter}
        originType={originType}
        actor={actor}
        datePreset={datePreset}
        customFrom={customFrom}
        customTo={customTo}
        onTagCodeChange={(value) => applyFilters({ tagCode: value })}
        onStatusChange={(value) => applyFilters({ status: value })}
        onOriginTypeChange={(value) => applyFilters({ originType: value })}
        onActorChange={(value) => applyFilters({ actor: value })}
        onDatePresetChange={(value) => applyFilters({ datePreset: value })}
        onCustomFromChange={(value) => applyFilters({ customFrom: value })}
        onCustomToChange={(value) => applyFilters({ customTo: value })}
      />

      <AuditLogTable
        rows={rows}
        errorCode={errorCode}
        errorMessage={errorMessage}
        entityLabels={entityLabels}
        filterSummary={filterSummary}
        onResetFilters={resetFilters}
        onRowSelect={(row) => {
          setSelectedRow(row);
          setDetailOpen(true);
        }}
      />

      <AuditEntryDetailDialog
        row={selectedRow}
        open={detailOpen}
        onOpenChange={setDetailOpen}
      />

      <div className="flex items-center justify-between gap-2">
        <p className="font-mono text-sm tabular-nums text-muted-foreground">
          {paginationLabel} · {PAGE_SIZE} per page
        </p>
        <div className="flex gap-2">
          <Button
            variant="secondary"
            size="sm"
            disabled={!auditHasPreviousPage(page)}
            onClick={() => setPage((prev) => Math.max(0, prev - 1))}
          >
            Previous
          </Button>
          <Button
            variant="secondary"
            size="sm"
            disabled={!auditHasNextPage(page, totalPages, totalElements)}
            onClick={() => setPage((prev) => prev + 1)}
          >
            Next
          </Button>
        </div>
      </div>
      </>
      ) : null}
    </div>
  );
}

export function AuditConsoleFallback() {
  return (
    <div className="flex flex-col gap-4">
      <ConsoleHeaderFallback />
      <PageTitleWithInfo termId="audit.page.title">
        <ConsolePageTitle>Command Audit Logbook</ConsolePageTitle>
      </PageTitleWithInfo>
      <div className="rounded-lg border border-border bg-card px-4 py-8 text-center text-sm text-muted-foreground">
        Loading audit log…
      </div>
    </div>
  );
}