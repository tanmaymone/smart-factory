"use client";

import Link from "next/link";
import { RefreshCw } from "lucide-react";
import { useEffect, useMemo, useState } from "react";
import {
  ConsoleHeader,
  ConsoleHeaderFallback,
} from "@/components/ConsoleHeader";
import { ConsolePageTitle } from "@/components/ConsolePageTitle";
import { PageTitleWithInfo } from "@/components/help/PageTitleWithInfo";
import { CatalogNotice } from "@/components/CatalogNotice";
import { LogbookConsoleNav } from "@/components/logbook/LogbookConsoleNav";
import { LogbookQrPrintSheet } from "@/components/logbook/LogbookQrPrintSheet";
import { CommandButtonWithInfo } from "@/components/help/CommandButtonWithInfo";
import { InfoDisclosure } from "@/components/help/InfoDisclosure";
import { Button } from "@/components/ui/button";
import { Checkbox } from "@/components/ui/checkbox";
import { useRegistryCatalogSelection } from "@/hooks/useRegistryCatalogSelection";
import { useAuth } from "@/components/AuthProvider";
import { canAdminLogbook } from "@/lib/authPolicy";
import {
  logbookAllAreasLabel,
  logbookAreaWord,
  logbookQrBatchHint,
} from "@/lib/logbookAreaLabels";
import { buildLogbookHref } from "@/lib/logbookConsoleRoutes";
import {
  batchQrZipUrl,
  equipmentQrPngUrl,
  listLogbookEquipment,
  parseLogbookError,
} from "@/lib/logbookApi";
import { filenameFromContentDisposition, triggerFileDownload } from "@/lib/saveBrowserDownload";
import type { LogbookEquipmentResponse } from "@/lib/logbookTypes";
import { logbookSelectedLineLabel, logbookAllLinesInSiteLabel, logbookSelectSiteBeforeZip, resolveEntityLabels } from "@/lib/entityLabels";
import { useScopedRequestGeneration } from "@/lib/useScopedRequestGeneration";
import { useSearchParams } from "next/navigation";
import { cn } from "@/lib/utils";

const UNASSIGNED = "Unassigned";

function areaKey(areaName: string | null): string {
  const trimmed = areaName?.trim();
  return trimmed ? trimmed : UNASSIGNED;
}

type ScopeMode = "line" | "plant";

export function LogbookQrConsole() {
  const searchParams = useSearchParams();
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
  const entityLabels = resolveEntityLabels(selection.site);
  const lineName = catalog
    .find((s) => s.id === selection.siteId)
    ?.lines?.find((l) => l.id === selection.lineId)?.name;
  const areaWord = logbookAreaWord({
    lineLabel: entityLabels.lineLabel,
    lineName,
    lineId: selection.lineId,
  });
  const areaInput = { lineLabel: entityLabels.lineLabel, lineName, lineId: selection.lineId };

  const [rows, setRows] = useState<LogbookEquipmentResponse[]>([]);
  const [scopeMode, setScopeMode] = useState<ScopeMode>("line");
  const [areaFilter, setAreaFilter] = useState("");
  const [selectedIds, setSelectedIds] = useState<Set<string>>(() => new Set());
  const [listLoading, setListLoading] = useState(false);
  const [zipBusy, setZipBusy] = useState(false);
  const [message, setMessage] = useState<string | null>(null);
  const { bumpGeneration } = useScopedRequestGeneration();

  const plantWide = scopeMode === "plant";

  const [refreshNonce, setRefreshNonce] = useState(0);

  useEffect(() => {
    if (!admin || !selection.siteId) return;
    const controller = new AbortController();
    setListLoading(true);
    setMessage(null);
    const lineId = plantWide ? undefined : selection.lineId;
    void listLogbookEquipment(selection.siteId, lineId, undefined, controller.signal)
      .then((data) => {
        if (controller.signal.aborted) return;
        setRows(data);
      })
      .catch((err) => {
        if (controller.signal.aborted) return;
        setMessage(err instanceof Error ? err.message : "Load failed");
        setRows([]);
      })
      .finally(() => {
        if (!controller.signal.aborted) setListLoading(false);
      });
    return () => controller.abort();
  }, [admin, plantWide, selection.lineId, selection.siteId, refreshNonce]);

  const setScope = (mode: ScopeMode) => {
    if (mode === scopeMode) return;
    setScopeMode(mode);
    setAreaFilter("");
    setSelectedIds(new Set());
    bumpGeneration();
  };

  const areas = useMemo(() => {
    const names = new Set<string>();
    for (const row of rows) {
      const key = areaKey(row.areaName);
      if (key !== UNASSIGNED) names.add(key);
    }
    return [...names].sort((a, b) => a.localeCompare(b));
  }, [rows]);

  const activeArea = areaFilter && areas.includes(areaFilter) ? areaFilter : "";

  const visibleRows = useMemo(() => {
    return rows.filter((row) => {
      if (!activeArea) return true;
      return areaKey(row.areaName) === activeArea;
    });
  }, [activeArea, rows]);

  const grouped = useMemo(() => {
    const map = new Map<string, LogbookEquipmentResponse[]>();
    for (const row of visibleRows) {
      const key = areaKey(row.areaName);
      const list = map.get(key) ?? [];
      list.push(row);
      map.set(key, list);
    }
    return [...map.entries()].sort((a, b) => a[0].localeCompare(b[0]));
  }, [visibleRows]);

  const equipmentCount = visibleRows.length;
  const actionsLocked = listLoading || zipBusy;
  const zipDisabled =
    actionsLocked || !selection.siteId || equipmentCount === 0;
  const zipDisabledReason = !selection.siteId
    ? logbookSelectSiteBeforeZip(entityLabels)
    : equipmentCount === 0
      ? "No equipment in this scope."
      : listLoading
        ? "Loading equipment…"
        : undefined;

  const saveResponse = async (response: Response, fallback: string) => {
    if (!response.ok) {
      setMessage(parseLogbookError(await response.json().catch(() => null)).message);
      return;
    }
    const blob = await response.blob();
    const filename = filenameFromContentDisposition(response.headers.get("Content-Disposition"), fallback);
    triggerFileDownload(blob, filename);
  };

  const downloadZip = async (areaName?: string) => {
    if (!selection.siteId || zipDisabled) return;
    const named = areaName && areaName !== UNASSIGNED ? areaName : undefined;
    setZipBusy(true);
    setMessage(null);
    try {
      const scopedLine = plantWide ? undefined : selection.lineId;
      const response = await fetch(batchQrZipUrl(selection.siteId, scopedLine, named), {
        credentials: "same-origin",
        cache: "no-store",
      });
      await saveResponse(response, named ? `qr-${named}.zip` : "logbook-qr-batch.zip");
    } catch (err) {
      setMessage(err instanceof Error ? err.message : "Download failed");
    } finally {
      setZipBusy(false);
    }
  };

  const downloadPng = async (eq: LogbookEquipmentResponse) => {
    setZipBusy(true);
    try {
      const response = await fetch(equipmentQrPngUrl(eq.id), {
        credentials: "same-origin",
        cache: "no-store",
      });
      await saveResponse(response, `qr-${eq.businessId}.png`);
    } catch (err) {
      setMessage(err instanceof Error ? err.message : "Download failed");
    } finally {
      setZipBusy(false);
    }
  };

  const toggleSelect = (id: string, checked: boolean) => {
    setSelectedIds((prev) => {
      const next = new Set(prev);
      if (checked) next.add(id);
      else next.delete(id);
      return next;
    });
  };

  const printRows = useMemo(() => {
    if (selectedIds.size === 0) return visibleRows;
    return visibleRows.filter((r) => selectedIds.has(r.id));
  }, [selectedIds, visibleRows]);

  const catalogHref = buildLogbookHref("/logbook/catalog", searchParams);

  if (!admin) {
    return (
      <div className="rounded-md border border-border bg-card p-6 text-sm text-muted-foreground">
        Admin access required for QR assets.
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
        <ConsolePageTitle>QR assets</ConsolePageTitle>
      </PageTitleWithInfo>
      <LogbookConsoleNav />
      <CatalogNotice
        catalogLoading={catalogLoading}
        catalogError={catalogError}
        hasValidLineSelection={hasValidLineSelection}
        siteId={selection.siteId}
        entityLabels={entityLabels}
        onRetry={() => void refreshCatalog()}
      />
      {plantWide ? (
        <p className="rounded-md border border-amber-500/40 bg-amber-500/10 px-3 py-2 text-sm text-amber-200">
          Plant-wide scope: all {entityLabels.lineLabel.toLowerCase()}s in {selection.siteId}. Batch ZIPs omit a single
          line filter.
        </p>
      ) : null}
      <p className="text-sm text-muted-foreground">
        {logbookQrBatchHint(entityLabels, selection.lineId, lineName)}
      </p>
      <div className="flex flex-wrap items-end justify-between gap-3">
        <div className="flex flex-wrap items-end gap-3">
          <div className="flex flex-col gap-1">
            <span className="text-xs text-muted-foreground">Scope</span>
            <div className="flex rounded-md border border-border p-0.5">
              <button
                type="button"
                className={cn(
                  "rounded-sm px-3 py-1.5 text-sm font-medium",
                  !plantWide ? "bg-muted text-foreground" : "text-muted-foreground",
                )}
                onClick={() => setScope("line")}
              >
                {selection.lineId ? `${selection.lineId} only` : logbookSelectedLineLabel(entityLabels)}
              </button>
              <button
                type="button"
                className={cn(
                  "rounded-sm px-3 py-1.5 text-sm font-medium",
                  plantWide ? "bg-muted text-foreground" : "text-muted-foreground",
                )}
                onClick={() => setScope("plant")}
              >
                {logbookAllLinesInSiteLabel(entityLabels)}
              </button>
            </div>
          </div>
          <label className="flex flex-col gap-1 text-sm text-muted-foreground">
            {areaWord}
            <select
              aria-label={areaWord}
              className="h-9 rounded-md border border-border bg-background px-2 text-sm text-foreground"
              value={activeArea}
              disabled={listLoading}
              onChange={(e) => {
                setAreaFilter(e.target.value);
                setSelectedIds(new Set());
              }}
            >
              <option value="">{logbookAllAreasLabel(areaInput)}</option>
              {areas.map((name) => (
                <option key={name} value={name}>
                  {name}
                </option>
              ))}
            </select>
          </label>
        </div>
        <div className="flex flex-wrap items-center gap-2">
          <Button
            type="button"
            size="sm"
            variant="ghost"
            className="px-2"
            disabled={listLoading}
            aria-label="Refresh equipment list"
            onClick={() => setRefreshNonce((n) => n + 1)}
          >
            <RefreshCw className={cn("size-4", listLoading && "animate-spin")} />
          </Button>
          <CommandButtonWithInfo termId="logbook.qr-download" suppressAdjacentIcon showDisclosure={false}>
            <Button
              type="button"
              size="sm"
              disabled={zipDisabled}
              title={zipDisabledReason}
              onClick={() => void downloadZip(activeArea || undefined)}
            >
              Download ZIP
            </Button>
          </CommandButtonWithInfo>
          <Button
            type="button"
            size="sm"
            variant="secondary"
            disabled={actionsLocked || printRows.length === 0}
            onClick={() => window.print()}
          >
            Print label sheet
          </Button>
          <InfoDisclosure termId="logbook.qr-download" className="h-6 w-6 shrink-0" />
        </div>
      </div>
      {message ? <p className="text-sm text-amber-400">{message}</p> : null}
      {listLoading && rows.length === 0 ? (
        <p className="text-sm text-muted-foreground">Loading equipment…</p>
      ) : null}
      {!listLoading && equipmentCount === 0 ? (
        <QrEmptyState
          catalogHref={catalogHref}
          plantWide={plantWide}
          onSwitchPlant={() => setScope("plant")}
          entityLabels={entityLabels}
        />
      ) : null}
      {grouped.map(([name, equipment]) => (
        <section key={name} className="flex flex-col gap-3">
          <p className="font-display text-sm font-semibold tracking-wide">{name}</p>
          <ul className="grid gap-4 sm:grid-cols-2 lg:grid-cols-3">
            {equipment.map((eq) => (
              <QrEquipmentCard
                key={eq.id}
                eq={eq}
                checked={selectedIds.has(eq.id)}
                onChecked={(c) => toggleSelect(eq.id, c)}
                onPng={() => void downloadPng(eq)}
                paramCount={eq.parameters?.length ?? 0}
              />
            ))}
          </ul>
        </section>
      ))}
      <LogbookQrPrintSheet items={printRows} areaLabel={areaWord} />
    </div>
  );
}

function QrEmptyState({
  catalogHref,
  plantWide,
  onSwitchPlant,
  entityLabels,
}: {
  catalogHref: string;
  plantWide: boolean;
  onSwitchPlant: () => void;
  entityLabels: ReturnType<typeof resolveEntityLabels>;
}) {
  return (
    <div className="flex flex-col items-center gap-4 rounded-md border border-border bg-card px-6 py-10 text-center">
      <p className="text-sm text-muted-foreground">No equipment in this scope.</p>
      <div className="flex flex-wrap justify-center gap-2">
        <Button asChild size="sm">
          <Link href={catalogHref}>Import Catalog →</Link>
        </Button>
        {!plantWide ? (
          <Button type="button" size="sm" variant="secondary" onClick={onSwitchPlant}>
            {logbookAllLinesInSiteLabel(entityLabels)}
          </Button>
        ) : null}
      </div>
    </div>
  );
}

function QrEquipmentCard({
  eq,
  checked,
  onChecked,
  onPng,
  paramCount,
}: {
  eq: LogbookEquipmentResponse;
  checked: boolean;
  onChecked: (checked: boolean) => void;
  onPng: () => void;
  paramCount: number;
}) {
  const zone = eq.areaName?.trim() ? eq.areaName : "—";
  return (
    <li className="rounded-md border border-border bg-card p-3">
      <div className="mb-2 flex items-start gap-2">
        <Checkbox checked={checked} onCheckedChange={(v) => onChecked(v === true)} aria-label={`Select ${eq.businessId}`} />
        <div className="min-w-0 flex-1">
          <p className="font-mono text-sm">{eq.businessId}</p>
          <p className="text-xs text-muted-foreground">
            {eq.siteId} · {eq.lineId}
          </p>
          <span className="mt-1 inline-block rounded border border-border px-1.5 py-0.5 text-compact text-muted-foreground">
            {zone} · {paramCount} params
          </span>
        </div>
      </div>
      {/* eslint-disable-next-line @next/next/no-img-element */}
      <img
        src={equipmentQrPngUrl(eq.id)}
        alt={`QR for ${eq.businessId}`}
        className="w-full max-w-[160px] rounded border border-border bg-white p-2"
      />
      <Button type="button" size="sm" variant="secondary" className="mt-2" onClick={onPng}>
        PNG
      </Button>
    </li>
  );
}