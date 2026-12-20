"use client";

import Link from "next/link";
import { usePathname, useSearchParams } from "next/navigation";
import { useEffect, useState } from "react";
import { useAuth } from "@/components/AuthProvider";
import { InfoDisclosure } from "@/components/help/InfoDisclosure";
import {
  canAdminLogbook,
  canApproveLogbookCorrection,
  canReadReports,
} from "@/lib/authPolicy";
import { LOGBOOK_NAV_HELP_BY_LABEL } from "@/lib/help/consoleNavHelp";
import { fetchAdminCorrectionRequests } from "@/lib/logbookApi";
import {
  buildLogbookHref,
  LOGBOOK_CATALOG_QR_SUB,
  LOGBOOK_FIELD_TEAM_SUB,
  LOGBOOK_OPERATIONS_TABS,
  LOGBOOK_REPORTS_SUB_TABS,
  LOGBOOK_SETUP_TABS,
  logbookWorkspaceForPath,
  tabActive,
} from "@/lib/logbookConsoleRoutes";
import { useScopedRequestGeneration } from "@/lib/useScopedRequestGeneration";
import { normalizeId } from "@/lib/sites";
import { Badge } from "@/components/ui/badge";
import { cn } from "@/lib/utils";

function SubNav({
  tabs,
  pathname,
  searchParams,
}: {
  tabs: readonly { href: string; label: string }[];
  pathname: string;
  searchParams: URLSearchParams;
}) {
  return (
    <nav className="flex flex-wrap gap-2 border-b border-border pb-2 pl-1">
      {tabs.map((tab) => (
        <Link
          key={tab.href}
          href={buildLogbookHref(tab.href, searchParams)}
          className={cn(
            "rounded-md border px-2.5 py-1 text-compact font-medium",
            tabActive(pathname, tab.href)
              ? "border-border-emphasis bg-muted/80 text-foreground"
              : "border-transparent text-muted-foreground hover:bg-accent hover:text-foreground",
          )}
        >
          {tab.label}
        </Link>
      ))}
    </nav>
  );
}

export function LogbookWorkspaceNav() {
  const pathname = usePathname();
  const searchParams = useSearchParams();
  const { state } = useAuth();
  const role = state.status === "authenticated" ? state.user.role : null;
  const authReady = state.status !== "loading";
  const admin = canAdminLogbook(role);
  const approver = canApproveLogbookCorrection(role);
  const readReports = canReadReports(role);
  const workspace = logbookWorkspaceForPath(pathname);
  const siteId = normalizeId(searchParams.get("siteId"));
  const lineId = normalizeId(searchParams.get("lineId"));
  const [pendingCount, setPendingCount] = useState<number | null>(null);
  const { bumpGeneration, isCurrentGeneration } = useScopedRequestGeneration();

  useEffect(() => {
    if (!authReady || !approver || !siteId) {
      setPendingCount(null);
      return;
    }
    const gen = bumpGeneration();
    const controller = new AbortController();
    void fetchAdminCorrectionRequests(
      { status: "PENDING", siteId, lineId: lineId || undefined, page: 0, size: 1 },
      controller.signal,
    )
      .then((page) => {
        if (!isCurrentGeneration(gen)) return;
        setPendingCount(page.totalElements);
      })
      .catch(() => {
        if (!isCurrentGeneration(gen)) return;
        setPendingCount(null);
      });
    return () => controller.abort();
  }, [authReady, approver, siteId, lineId, bumpGeneration, isCurrentGeneration]);

  if (!workspace || !readReports) {
    return null;
  }

  const operationsTabs = LOGBOOK_OPERATIONS_TABS.filter((tab) => {
    if ("approverOnly" in tab && tab.approverOnly && !approver) return false;
    if (tab.href === "/logbook/reports" && !readReports) return false;
    return true;
  });

  const setupTabs = LOGBOOK_SETUP_TABS.filter(() => admin);

  const mainTabs = workspace === "operations" ? operationsTabs : setupTabs;

  return (
    <div className="flex flex-col gap-2">
      <nav className="flex flex-wrap gap-2 border-b border-border pb-3">
        {mainTabs.map((tab) => {
          const match = "match" in tab ? tab.match : undefined;
          const active = tabActive(pathname, tab.href, match);
          const label = tab.label;
          return (
            <div key={tab.href} className="flex items-center gap-0.5">
              <Link
                href={buildLogbookHref(tab.href, searchParams)}
                className={cn(
                  "rounded-md border px-3 py-1.5 text-sm font-medium",
                  active
                    ? "border-border-emphasis bg-muted text-foreground"
                    : "border-transparent text-muted-foreground hover:bg-accent hover:text-foreground",
                )}
              >
                <span className="inline-flex items-center gap-2">
                  {label}
                  {label === "Approvals" && pendingCount != null && pendingCount > 0 ? (
                    <Badge variant="amber" className="text-compact tabular-nums">
                      {pendingCount}
                    </Badge>
                  ) : null}
                </span>
              </Link>
              {LOGBOOK_NAV_HELP_BY_LABEL[label] ? (
                <InfoDisclosure termId={LOGBOOK_NAV_HELP_BY_LABEL[label]} className="h-8 w-8" />
              ) : null}
            </div>
          );
        })}
      </nav>
      {workspace === "operations" &&
      (pathname === "/logbook/reports" || pathname === "/logbook/export") ? (
        <SubNav
          tabs={LOGBOOK_REPORTS_SUB_TABS.filter((t) => !("adminOnly" in t && t.adminOnly) || admin)}
          pathname={pathname}
          searchParams={searchParams}
        />
      ) : null}
      {workspace === "setup" &&
      (pathname === "/logbook/catalog" || pathname === "/logbook/qr") ? (
        <SubNav tabs={LOGBOOK_CATALOG_QR_SUB} pathname={pathname} searchParams={searchParams} />
      ) : null}
      {workspace === "setup" &&
      (pathname === "/logbook/field-access" || pathname === "/logbook/assignments") ? (
        <SubNav tabs={LOGBOOK_FIELD_TEAM_SUB} pathname={pathname} searchParams={searchParams} />
      ) : null}
    </div>
  );
}