"use client";

import { useCallback, useEffect, useState } from "react";
import {
  ConsoleHeader,
  ConsoleHeaderFallback,
} from "@/components/ConsoleHeader";
import { ConsolePageTitle } from "@/components/ConsolePageTitle";
import { PageTitleWithInfo } from "@/components/help/PageTitleWithInfo";
import { CatalogNotice } from "@/components/CatalogNotice";
import { LogbookConsoleNav } from "@/components/logbook/LogbookConsoleNav";
import { LogbookTimelineEventRow } from "@/components/logbook/LogbookTimelineEventRow";
import {
  LogbookMonitorToolbar,
  type WindowPreset,
} from "@/components/logbook/LogbookMonitorToolbar";
import { windowFromPreset, windowSpanValid } from "@/components/logbook/logbookMonitorWindow";
import { Button } from "@/components/ui/button";
import { useRegistryCatalogSelection } from "@/hooks/useRegistryCatalogSelection";
import { useAuth } from "@/components/AuthProvider";
import { canReadLogbook } from "@/lib/authPolicy";
import { fetchShiftTimeline } from "@/lib/logbookApi";
import type { ShiftTimelineEventType, ShiftTimelinePageResponse } from "@/lib/logbookTypes";
import { cn } from "@/lib/utils";
import { resolveEntityLabels } from "@/lib/entityLabels";

export function LogbookShiftTimelineConsole() {
  const {
    selection,
    catalog,
    catalogLoading,
    catalogError,
    hasValidLineSelection,
    replaceSelection,
    refreshCatalog,
  } = useRegistryCatalogSelection();
  const { state } = useAuth();
  const role = state.status === "authenticated" ? state.user.role : null;
  const [allLines, setAllLines] = useState(false);
  const [preset, setPreset] = useState<WindowPreset>("12h");
  const [customFrom, setCustomFrom] = useState("");
  const [customTo, setCustomTo] = useState("");
  const [page, setPage] = useState(0);
  const [data, setData] = useState<ShiftTimelinePageResponse | null>(null);
  const [eventFilter, setEventFilter] = useState<ShiftTimelineEventType | "ALL">("ALL");
  const [error, setError] = useState<string | null>(null);
  const entityLabels = resolveEntityLabels(selection.site);
  const scopeReady = Boolean(selection.siteId) && (allLines || hasValidLineSelection);
  const { from, to } = windowFromPreset(preset, customFrom, customTo);

  const load = useCallback(async () => {
    if (!scopeReady || !canReadLogbook(role)) return;
    const spanError = windowSpanValid(from, to);
    if (spanError) {
      setError(spanError);
      setData(null);
      return;
    }
    setError(null);
    setData(
      await fetchShiftTimeline({
        siteId: selection.siteId,
        lineId: allLines ? undefined : selection.lineId,
        from,
        to,
        page,
        size: 50,
      }),
    );
  }, [allLines, from, page, role, scopeReady, selection.lineId, selection.siteId, to]);

  useEffect(() => {
    void load().catch((err) => setError(err instanceof Error ? err.message : "Load failed"));
  }, [load]);

  if (!canReadLogbook(role)) {
    return <p className="text-sm text-muted-foreground">Sign in with logbook read access.</p>;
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
      <PageTitleWithInfo termId="logbook.monitor.title">
        <ConsolePageTitle>Shift timeline</ConsolePageTitle>
      </PageTitleWithInfo>
      <LogbookConsoleNav />
      <CatalogNotice
        catalogLoading={catalogLoading}
        catalogError={catalogError}
        hasValidLineSelection={allLines ? Boolean(selection.siteId) : hasValidLineSelection}
        siteId={selection.siteId}
        entityLabels={entityLabels}
        onRetry={() => void refreshCatalog()}
      />
      <LogbookMonitorToolbar
        entityLabels={entityLabels}
        allLines={allLines}
        onAllLines={setAllLines}
        preset={preset}
        onPreset={(value) => {
          setPreset(value);
          setPage(0);
        }}
        customFrom={customFrom}
        customTo={customTo}
        onCustomFrom={setCustomFrom}
        onCustomTo={setCustomTo}
        tab="all"
        onTab={() => {}}
        area=""
        areas={[]}
        onArea={() => {}}
        search=""
        onSearch={() => {}}
        onRefresh={() => void load()}
        showFilters={false}
      />
      {error ? <p className="text-sm text-rose-400">{error}</p> : null}
      <div className="flex flex-wrap gap-2">
        {(
          [
            ["All", "ALL"],
            ["Governed commands", "COMMAND_AUDIT"],
            ["Round readings", "ROUND_READING"],
            ["Approved corrections", "READING_CORRECTION"],
          ] as const
        ).map(([label, value]) => (
          <button
            key={value}
            type="button"
            className={cn(
              "rounded-md border px-3 py-1.5 text-sm font-medium",
              eventFilter === value
                ? "border-border-emphasis bg-muted text-foreground"
                : "border-transparent text-muted-foreground hover:bg-accent",
            )}
            onClick={() => setEventFilter(value)}
          >
            {label}
          </button>
        ))}
      </div>
      {data ? (
        <p className="text-sm text-muted-foreground">
          {data.totalElements} events · page {data.page + 1} of {Math.max(data.totalPages, 1)}
          {eventFilter !== "ALL" ? (
            <>
              {" "}
              · showing{" "}
              {
                data.items.filter((item) => item.eventType === eventFilter).length
              }{" "}
              of {data.items.length} on this page
            </>
          ) : null}
        </p>
      ) : null}
      <ul className="rounded-md border border-border bg-card px-4">
        {data?.items
          .filter((item) => eventFilter === "ALL" || item.eventType === eventFilter)
          .map((item) => (
            <LogbookTimelineEventRow key={`${item.eventId}-${item.eventType}`} item={item} />
          ))}
      </ul>
      {data &&
      data.items.filter((item) => eventFilter === "ALL" || item.eventType === eventFilter).length ===
        0 ? (
        <p className="text-sm text-muted-foreground">
          No matching events on this page — check other pages.
        </p>
      ) : null}
      <div className="flex gap-2">
        <Button type="button" size="sm" variant="secondary" disabled={page <= 0} onClick={() => setPage((p) => p - 1)}>
          Previous
        </Button>
        <Button
          type="button"
          size="sm"
          variant="secondary"
          disabled={!data || page + 1 >= data.totalPages}
          onClick={() => setPage((p) => p + 1)}
        >
          Next
        </Button>
      </div>
    </div>
  );
}