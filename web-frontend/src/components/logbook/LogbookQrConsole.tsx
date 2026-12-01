"use client";

import { useCallback, useEffect, useState } from "react";
import {
  ConsoleHeader,
  ConsoleHeaderFallback,
} from "@/components/ConsoleHeader";
import { ConsolePageTitle } from "@/components/ConsolePageTitle";
import { CatalogNotice } from "@/components/CatalogNotice";
import { LogbookConsoleNav } from "@/components/logbook/LogbookConsoleNav";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { useRegistryCatalogSelection } from "@/hooks/useRegistryCatalogSelection";
import { useAuth } from "@/components/AuthProvider";
import { canAdminLogbook } from "@/lib/authPolicy";
import {
  batchQrZipUrl,
  equipmentQrPngUrl,
  listLogbookEquipment,
  parseLogbookError,
} from "@/lib/logbookApi";
import type { LogbookEquipmentResponse } from "@/lib/logbookTypes";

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
  const [rows, setRows] = useState<LogbookEquipmentResponse[]>([]);
  const [allLinesInSite, setAllLinesInSite] = useState(false);
  const [areaFilter, setAreaFilter] = useState("");
  const [message, setMessage] = useState<string | null>(null);

  const reload = useCallback(async () => {
    if (!admin || !selection.siteId) return;
    const lineId = allLinesInSite ? undefined : selection.lineId;
    const data = await listLogbookEquipment(selection.siteId, lineId, areaFilter || undefined);
    setRows(data);
  }, [admin, allLinesInSite, areaFilter, selection.lineId, selection.siteId]);

  useEffect(() => {
    if (!admin) return;
    // eslint-disable-next-line react-hooks/set-state-in-effect -- equipment list fetch on scope
    void reload().catch((err) => setMessage(err instanceof Error ? err.message : "Load failed"));
  }, [admin, reload]);

  if (!admin) {
    return (
      <div className="rounded-md border border-border bg-card p-6 text-sm text-muted-foreground">
        Admin access required for QR assets.
      </div>
    );
  }

  const downloadZip = async () => {
    if (!selection.siteId) {
      setMessage("Select a site before downloading batch ZIP.");
      return;
    }
    const lineId = allLinesInSite ? undefined : selection.lineId;
    const url = batchQrZipUrl(selection.siteId, lineId, areaFilter || undefined);
    const response = await fetch(url, { credentials: "same-origin", cache: "no-store" });
    if (!response.ok) {
      setMessage(parseLogbookError(await response.json().catch(() => null)).message);
      return;
    }
    const blob = await response.blob();
    const a = document.createElement("a");
    a.href = URL.createObjectURL(blob);
    a.download = "logbook-qr-batch.zip";
    a.click();
    URL.revokeObjectURL(a.href);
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
      <ConsolePageTitle>QR assets</ConsolePageTitle>
      <LogbookConsoleNav />
      <CatalogNotice
        catalogLoading={catalogLoading}
        catalogError={catalogError}
        hasValidLineSelection={hasValidLineSelection}
        siteId={selection.siteId}
        onRetry={() => void refreshCatalog()}
      />
      <div className="flex flex-wrap items-end gap-3">
        <label className="flex flex-col gap-1 text-sm text-muted-foreground">
          Area filter
          <Input value={areaFilter} onChange={(e) => setAreaFilter(e.target.value)} className="w-48" />
        </label>
        <label className="flex items-center gap-2 text-sm text-muted-foreground">
          <input
            type="checkbox"
            checked={allLinesInSite}
            onChange={(e) => setAllLinesInSite(e.target.checked)}
          />
          All lines in site
        </label>
        <Button type="button" size="sm" onClick={() => void reload()}>
          Refresh
        </Button>
        <Button type="button" size="sm" variant="secondary" onClick={() => void downloadZip()}>
          Download batch ZIP
        </Button>
      </div>
      {message ? <p className="text-sm text-amber-400">{message}</p> : null}
      <ul className="grid gap-4 sm:grid-cols-2 lg:grid-cols-3">
        {rows.map((eq) => (
          <li key={eq.id} className="rounded-md border border-border bg-card p-3">
            <p className="font-mono text-sm">{eq.businessId}</p>
            <p className="text-xs text-muted-foreground">
              {eq.siteId} · {eq.lineId} {eq.areaName ? `· ${eq.areaName}` : ""}
            </p>
            {/* eslint-disable-next-line @next/next/no-img-element */}
            <img
              src={equipmentQrPngUrl(eq.id)}
              alt={`QR for ${eq.businessId}`}
              className="mt-2 w-full max-w-[200px] rounded border border-border bg-white p-2"
            />
            <Button type="button" size="sm" variant="secondary" className="mt-2" asChild>
              <a href={equipmentQrPngUrl(eq.id)} download={`qr-${eq.businessId}.png`}>
                PNG
              </a>
            </Button>
          </li>
        ))}
      </ul>
    </div>
  );
}