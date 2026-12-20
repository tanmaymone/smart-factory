"use client";

import { useCallback, useEffect, useMemo, useState } from "react";
import {
  ConsoleHeader,
  ConsoleHeaderFallback,
} from "@/components/ConsoleHeader";
import { ConsolePageTitle } from "@/components/ConsolePageTitle";
import { PageTitleWithInfo } from "@/components/help/PageTitleWithInfo";
import { CatalogNotice } from "@/components/CatalogNotice";
import { LogbookConsoleNav } from "@/components/logbook/LogbookConsoleNav";
import { CommandButtonWithInfo } from "@/components/help/CommandButtonWithInfo";
import { InfoDisclosure } from "@/components/help/InfoDisclosure";
import { Button } from "@/components/ui/button";
import { useRegistryCatalogSelection } from "@/hooks/useRegistryCatalogSelection";
import { useAuth } from "@/components/AuthProvider";
import { canAdminLogbook } from "@/lib/authPolicy";
import {
  batchQrZipUrl,
  equipmentQrPngUrl,
  listLogbookEquipment,
  parseLogbookError,
} from "@/lib/logbookApi";
import { filenameFromContentDisposition, triggerFileDownload } from "@/lib/saveBrowserDownload";
import type { LogbookEquipmentResponse } from "@/lib/logbookTypes";
import {
  logbookAllLinesInSiteLabel,
  logbookQrBatchHint,
  logbookSelectSiteBeforeZip,
  resolveEntityLabels,
  type ResolvedEntityLabels,
} from "@/lib/entityLabels";

const UNASSIGNED = "Unassigned";

function areaKey(areaName: string | null): string {
  const trimmed = areaName?.trim();
  return trimmed ? trimmed : UNASSIGNED;
}

function useQrDownloads(
  siteId: string | undefined,
  lineId: string | undefined,
  allLines: boolean,
  entityLabels: ResolvedEntityLabels,
) {
  const [message, setMessage] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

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
    if (!siteId) {
      setMessage(logbookSelectSiteBeforeZip(entityLabels));
      return;
    }
    const named = areaName && areaName !== UNASSIGNED ? areaName : undefined;
    setBusy(true);
    setMessage(null);
    try {
      const scopedLine = allLines ? undefined : lineId;
      const response = await fetch(batchQrZipUrl(siteId, scopedLine, named), {
        credentials: "same-origin",
        cache: "no-store",
      });
      await saveResponse(response, named ? `qr-${named}.zip` : "logbook-qr-batch.zip");
    } catch (err) {
      setMessage(err instanceof Error ? err.message : "Download failed");
    } finally {
      setBusy(false);
    }
  };

  const downloadPng = async (eq: LogbookEquipmentResponse) => {
    setBusy(true);
    setMessage(null);
    try {
      const response = await fetch(equipmentQrPngUrl(eq.id), {
        credentials: "same-origin",
        cache: "no-store",
      });
      await saveResponse(response, `qr-${eq.businessId}.png`);
    } catch (err) {
      setMessage(err instanceof Error ? err.message : "Download failed");
    } finally {
      setBusy(false);
    }
  };

  return { message, setMessage, busy, downloadZip, downloadPng };
}

export function LogbookQrConsole() {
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
  const [rows, setRows] = useState<LogbookEquipmentResponse[]>([]);
  const [allLinesInSite, setAllLinesInSite] = useState(false);
  const [area, setArea] = useState("");
  const { message, setMessage, busy, downloadZip, downloadPng } = useQrDownloads(
    selection.siteId,
    selection.lineId,
    allLinesInSite,
    entityLabels,
  );

  const reload = useCallback(async () => {
    if (!admin || !selection.siteId) return;
    const lineId = allLinesInSite ? undefined : selection.lineId;
    const data = await listLogbookEquipment(selection.siteId, lineId);
    setRows(data);
  }, [admin, allLinesInSite, selection.lineId, selection.siteId]);

  useEffect(() => {
    if (!admin) return;
    // eslint-disable-next-line react-hooks/set-state-in-effect -- equipment list fetch on scope
    void reload().catch((err) => setMessage(err instanceof Error ? err.message : "Load failed"));
  }, [admin, reload, setMessage]);

  const areas = useMemo(() => {
    const names = new Set<string>();
    for (const row of rows) {
      const key = areaKey(row.areaName);
      if (key !== UNASSIGNED) names.add(key);
    }
    return [...names].sort((a, b) => a.localeCompare(b));
  }, [rows]);

  const activeArea = area && areas.includes(area) ? area : "";

  const grouped = useMemo(() => {
    const map = new Map<string, LogbookEquipmentResponse[]>();
    for (const row of rows) {
      const key = areaKey(row.areaName);
      if (activeArea && key !== activeArea) continue;
      const list = map.get(key) ?? [];
      list.push(row);
      map.set(key, list);
    }
    return [...map.entries()].sort((a, b) => a[0].localeCompare(b[0]));
  }, [activeArea, rows]);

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
      <p className="text-sm text-muted-foreground">{logbookQrBatchHint(entityLabels)}</p>
      <div className="flex flex-wrap items-end gap-3">
        <label className="flex flex-col gap-1 text-sm text-muted-foreground">
          Area
          <select
            aria-label="Area"
            className="h-9 rounded-md border border-border bg-background px-2 text-sm text-foreground"
            value={activeArea}
            onChange={(e) => setArea(e.target.value)}
          >
            <option value="">All areas</option>
            {areas.map((name) => (
              <option key={name} value={name}>
                {name}
              </option>
            ))}
          </select>
        </label>
        <label className="flex items-center gap-2 text-sm text-muted-foreground">
          <input
            type="checkbox"
            checked={allLinesInSite}
            onChange={(e) => setAllLinesInSite(e.target.checked)}
          />
          {logbookAllLinesInSiteLabel(entityLabels)}
        </label>
        <Button type="button" size="sm" disabled={busy} onClick={() => void reload()}>
          Refresh
        </Button>
        <CommandButtonWithInfo
          termId="logbook.qr-download"
          suppressAdjacentIcon
          showDisclosure={false}
        >
          <Button
            type="button"
            size="sm"
            variant="secondary"
            disabled={busy}
            onClick={() => void downloadZip(activeArea || undefined)}
          >
            {activeArea ? `Download ${activeArea}` : "Download all areas"}
          </Button>
        </CommandButtonWithInfo>
        <InfoDisclosure termId="logbook.qr-download" className="h-6 w-6 shrink-0" />
      </div>
      {message ? <p className="text-sm text-amber-400">{message}</p> : null}
      {grouped.length === 0 ? (
        <p className="text-sm text-muted-foreground">No equipment in this scope.</p>
      ) : null}
      {grouped.map(([name, equipment]) => (
        <section key={name} className="flex flex-col gap-3">
          <div className="flex flex-wrap items-center justify-between gap-2">
            <h2 className="font-display text-sm font-semibold tracking-wide">{name}</h2>
            {name !== UNASSIGNED ? (
              <CommandButtonWithInfo termId="logbook.qr-download" showDisclosure={false}>
                <Button
                  type="button"
                  size="sm"
                  variant="secondary"
                  disabled={busy}
                  aria-label={`Download ${name} ZIP`}
                  onClick={() => void downloadZip(name)}
                >
                  Download ZIP
                </Button>
              </CommandButtonWithInfo>
            ) : null}
          </div>
          <ul className="grid gap-4 sm:grid-cols-2 lg:grid-cols-3">
            {equipment.map((eq) => (
              <QrEquipmentCard key={eq.id} eq={eq} busy={busy} onPng={(row) => void downloadPng(row)} />
            ))}
          </ul>
        </section>
      ))}
    </div>
  );
}

function QrEquipmentCard({
  eq,
  busy,
  onPng,
}: {
  eq: LogbookEquipmentResponse;
  busy: boolean;
  onPng: (eq: LogbookEquipmentResponse) => void;
}) {
  return (
    <li className="rounded-md border border-border bg-card p-3">
      <p className="font-mono text-sm">{eq.businessId}</p>
      <p className="text-xs text-muted-foreground">
        {eq.siteId} · {eq.lineId}
        {eq.areaName ? ` · ${eq.areaName}` : ""}
      </p>
      {/* eslint-disable-next-line @next/next/no-img-element */}
      <img
        src={equipmentQrPngUrl(eq.id)}
        alt={`QR for ${eq.businessId}`}
        className="mt-2 w-full max-w-[200px] rounded border border-border bg-white p-2"
      />
      <CommandButtonWithInfo termId="logbook.qr-download" showDisclosure={false}>
        <Button type="button" size="sm" variant="secondary" className="mt-2" disabled={busy} onClick={() => onPng(eq)}>
          PNG
        </Button>
      </CommandButtonWithInfo>
    </li>
  );
}
