"use client";

import { useEffect, useMemo, useState } from "react";
import {
  ConsoleHeader,
  ConsoleHeaderFallback,
} from "@/components/ConsoleHeader";
import { ConsolePageTitle } from "@/components/ConsolePageTitle";
import { PageTitleWithInfo } from "@/components/help/PageTitleWithInfo";
import { CatalogNotice } from "@/components/CatalogNotice";
import { LogbookConsoleNav } from "@/components/logbook/LogbookConsoleNav";
import {
  LogbookMonitorToolbar,
  type WindowPreset,
} from "@/components/logbook/LogbookMonitorToolbar";
import { windowFromPreset, windowSpanValid } from "@/components/logbook/logbookMonitorWindow";
import { CommandButtonWithInfo } from "@/components/help/CommandButtonWithInfo";
import { Button } from "@/components/ui/button";
import { useRegistryCatalogSelection } from "@/hooks/useRegistryCatalogSelection";
import { useAuth } from "@/components/AuthProvider";
import { canAdminLogbook } from "@/lib/authPolicy";
import { fetchExportCount, readingsExportCsvUrl } from "@/lib/logbookApi";
import { resolveEntityLabels } from "@/lib/entityLabels";

export function LogbookExportConsole() {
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
  const admin = canAdminLogbook(role);
  const [allLines, setAllLines] = useState(false);
  const [preset, setPreset] = useState<WindowPreset>("12h");
  const [customFrom, setCustomFrom] = useState("");
  const [customTo, setCustomTo] = useState("");
  const [count, setCount] = useState<number | null>(null);
  const [error, setError] = useState<string | null>(null);
  const entityLabels = resolveEntityLabels(selection.site);
  const scopeReady = Boolean(selection.siteId) && (allLines || hasValidLineSelection);
  const { from, to } = windowFromPreset(preset, customFrom, customTo);
  const query = useMemo(
    () => ({
      siteId: selection.siteId,
      lineId: allLines ? undefined : selection.lineId,
      from,
      to,
    }),
    [allLines, from, selection.lineId, selection.siteId, to],
  );

  useEffect(() => {
    if (!admin || !scopeReady) return;
    const spanError = windowSpanValid(from, to);
    if (spanError) {
      setCount(null);
      setError(spanError);
      return;
    }
    setError(null);
    const controller = new AbortController();
    void fetchExportCount(query, controller.signal)
      .then((res) => setCount(res.count))
      .catch((err) => setError(err instanceof Error ? err.message : "Count failed"));
    return () => controller.abort();
  }, [admin, from, query, scopeReady, to]);

  if (!admin) {
    return (
      <div className="rounded-md border border-border bg-card p-6 text-sm text-muted-foreground">
        Admin access required for readings export.
      </div>
    );
  }

  const download = async () => {
    const spanError = windowSpanValid(from, to);
    if (spanError) {
      setError(spanError);
      return;
    }
    const url = readingsExportCsvUrl(query);
    const response = await fetch(url, { credentials: "include" });
    if (!response.ok) {
      setError("CSV export failed.");
      return;
    }
    const blob = await response.blob();
    const linePart = query.lineId ? `-${query.lineId}` : "";
    const filename = `logbook-readings-${query.siteId}${linePart}.csv`;
    const anchor = document.createElement("a");
    anchor.href = URL.createObjectURL(blob);
    anchor.download = filename;
    anchor.click();
    URL.revokeObjectURL(anchor.href);
  };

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
        <ConsolePageTitle>Readings CSV export</ConsolePageTitle>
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
        onPreset={setPreset}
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
        onRefresh={() => {}}
        showFilters={false}
      />
      {error ? <p className="text-sm text-rose-400">{error}</p> : null}
      <p className="text-sm text-muted-foreground">
        Rows in window:{" "}
        <span className="font-mono text-foreground tabular-nums slashed-zero">{count ?? "—"}</span>
      </p>
      <CommandButtonWithInfo termId="logbook.export-download">
        <Button
          type="button"
          disabled={!scopeReady || count === null || Boolean(error)}
          onClick={() => void download()}
        >
          Download CSV
        </Button>
      </CommandButtonWithInfo>
    </div>
  );
}