"use client";

import Link from "next/link";
import {
  ConsoleHeader,
  ConsoleHeaderFallback,
} from "@/components/ConsoleHeader";
import { ConsolePageTitle } from "@/components/ConsolePageTitle";
import { CatalogNotice } from "@/components/CatalogNotice";
import { LogbookConsoleNav } from "@/components/logbook/LogbookConsoleNav";
import { useRegistryCatalogSelection } from "@/hooks/useRegistryCatalogSelection";
import { useAuth } from "@/components/AuthProvider";
import { canAdminLogbook, canReadLogbook } from "@/lib/authPolicy";

export function LogbookMonitorPlaceholder() {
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

  if (!canReadLogbook(role)) {
    return <p className="text-sm text-muted-foreground">Sign in with logbook read access.</p>;
  }

  const qs =
    selection.siteId && selection.lineId
      ? `?siteId=${encodeURIComponent(selection.siteId)}&lineId=${encodeURIComponent(selection.lineId)}`
      : "";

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
      <ConsolePageTitle>Round logbook monitor</ConsolePageTitle>
      <LogbookConsoleNav />
      <CatalogNotice
        catalogLoading={catalogLoading}
        catalogError={catalogError}
        hasValidLineSelection={hasValidLineSelection}
        siteId={selection.siteId}
        onRetry={() => void refreshCatalog()}
      />
      <div className="rounded-md border border-border bg-card p-6 text-sm text-muted-foreground">
        <p>
          Supervisor monitor board (attention filters, trend drill-down, CSV export) ships in Step
          M5.5.
        </p>
        {canAdminLogbook(role) ? (
          <ul className="mt-4 list-inside list-disc space-y-1 text-foreground">
            <li>
              <Link href={`/logbook/catalog${qs}`} className="text-compact underline">
                Catalog import & parameters
              </Link>
            </li>
            <li>
              <Link href={`/logbook/qr${qs}`} className="text-compact underline">
                QR PNG & batch ZIP
              </Link>
            </li>
            <li>
              <Link href={`/logbook/field-access${qs}`} className="text-compact underline">
                Field credential enrollment
              </Link>
            </li>
          </ul>
        ) : null}
      </div>
    </div>
  );
}

export function LogbookMonitorPlaceholderFallback() {
  return <ConsoleHeaderFallback />;
}