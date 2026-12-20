"use client";

import {
  ConsoleHeader,
  ConsoleHeaderFallback,
} from "@/components/ConsoleHeader";
import { ConsolePageTitle } from "@/components/ConsolePageTitle";
import { PageTitleWithInfo } from "@/components/help/PageTitleWithInfo";
import { LogbookAuditFeedPanel } from "@/components/logbook/LogbookAuditFeedPanel";
import { LogbookConsoleNav } from "@/components/logbook/LogbookConsoleNav";
import { useRegistryCatalogSelection } from "@/hooks/useRegistryCatalogSelection";
import { useAuth } from "@/components/AuthProvider";
import { canAdminLogbook } from "@/lib/authPolicy";

export function LogbookAuditConsole() {
  const { selection, catalog, catalogLoading, replaceSelection } = useRegistryCatalogSelection();
  const { state } = useAuth();
  const role = state.status === "authenticated" ? state.user.role : null;
  const admin = canAdminLogbook(role);

  if (!admin) {
    return (
      <div className="rounded-md border border-border bg-card p-6 text-sm text-muted-foreground">
        Admin access required for logbook audit feed.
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
        <ConsolePageTitle>Logbook audit</ConsolePageTitle>
      </PageTitleWithInfo>
      <LogbookConsoleNav />
      <LogbookAuditFeedPanel siteId={selection.siteId} lineId={selection.lineId} enabled />
    </div>
  );
}