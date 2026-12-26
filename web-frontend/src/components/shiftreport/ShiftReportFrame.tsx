"use client";

import type { ReactNode } from "react";
import { ConsoleHeader, ConsoleHeaderFallback } from "@/components/ConsoleHeader";
import { ConsolePageTitle } from "@/components/ConsolePageTitle";
import { PageTitleWithInfo } from "@/components/help/PageTitleWithInfo";
import { ShiftReportProvider, useShiftReportConsole } from "@/components/shiftreport/ShiftReportContext";
import { ShiftReportSubnav } from "@/components/shiftreport/ShiftReportSubnav";
import { CatalogNotice } from "@/components/CatalogNotice";

function ShiftReportChrome({ children }: { children: ReactNode }) {
  const ctx = useShiftReportConsole();
  if (!ctx.canRead) {
    return (
      <div className="space-y-6">
        <ConsoleHeaderFallback />
        <p className="text-sm text-muted-foreground">Sign in to view shift reports.</p>
      </div>
    );
  }

  return (
    <div className="space-y-6">
      {ctx.catalogLoading ? (
        <ConsoleHeaderFallback />
      ) : (
        <ConsoleHeader
          catalog={ctx.catalog}
          siteId={ctx.selection.siteId}
          lineId={ctx.selection.lineId}
          onSiteChange={(siteId) => ctx.replaceSelection(siteId, ctx.selection.lineId)}
          onLineChange={(lineId) => ctx.replaceSelection(ctx.selection.siteId, lineId)}
          showStream={false}
        />
      )}
      <PageTitleWithInfo termId="shift.page.title">
        <ConsolePageTitle>Shift reports</ConsolePageTitle>
      </PageTitleWithInfo>
      <ShiftReportSubnav />
      <CatalogNotice
        catalogLoading={ctx.catalogLoading}
        catalogError={ctx.catalogError}
        hasValidLineSelection={ctx.hasValidLineSelection}
        siteId={ctx.selection.siteId}
        entityLabels={ctx.entityLabels}
        onRetry={() => void ctx.refreshCatalog()}
      />
      {ctx.mutationsDisabled || ctx.banner ? (
        <div
          className="rounded-md border border-amber-500/40 bg-amber-500/10 px-3 py-2 text-sm text-amber-200"
          role="status"
        >
          {ctx.mutationsDisabled ? "Shift report mutations are disabled on the server. " : null}
          {ctx.banner}
        </div>
      ) : null}
      {children}
    </div>
  );
}

export function ShiftReportFrame({ children }: { children: ReactNode }) {
  return (
    <ShiftReportProvider>
      <ShiftReportChrome>{children}</ShiftReportChrome>
    </ShiftReportProvider>
  );
}

export function ShiftReportFrameFallback() {
  return <ConsoleHeaderFallback />;
}