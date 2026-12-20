"use client";

import Link from "next/link";
import { usePathname, useSearchParams } from "next/navigation";
import { useAuth } from "@/components/AuthProvider";
import { canAdminLogbook } from "@/lib/authPolicy";
import { InfoDisclosure } from "@/components/help/InfoDisclosure";
import { LOGBOOK_NAV_HELP_BY_LABEL } from "@/lib/help/consoleNavHelp";
import { cn } from "@/lib/utils";

const TABS = [
  { href: "/logbook/monitor", label: "Monitor" },
  { href: "/logbook/reports", label: "Area reports" },
  { href: "/logbook/reports/formats", label: "Report formats", admin: true },
  { href: "/logbook/timeline", label: "Shift timeline" },
  { href: "/logbook/export", label: "Export CSV", admin: true },
  { href: "/logbook/catalog", label: "Catalog", admin: true },
  { href: "/logbook/qr", label: "QR assets", admin: true },
  { href: "/logbook/field-access", label: "Field access", admin: true },
  { href: "/logbook/approvals", label: "Approvals", admin: true },
  { href: "/logbook/assignments", label: "Assignments", admin: true },
  { href: "/logbook/audit", label: "Audit", admin: true },
] as const;

export function LogbookConsoleNav() {
  const pathname = usePathname();
  const searchParams = useSearchParams();
  const { state } = useAuth();
  const role = state.status === "authenticated" ? state.user.role : null;
  const admin = canAdminLogbook(role);
  const siteId = searchParams.get("siteId") ?? "";
  const lineId = searchParams.get("lineId") ?? "";
  const qs = siteId && lineId ? `?siteId=${encodeURIComponent(siteId)}&lineId=${encodeURIComponent(lineId)}` : "";

  return (
    <nav className="flex flex-wrap gap-2 border-b border-border pb-3">
      {TABS.map((tab) => {
        if ("admin" in tab && tab.admin && !admin) return null;
        const href = `${tab.href}${qs}`;
        const active = pathname === tab.href || pathname.startsWith(`${tab.href}/`);
        const helpId = LOGBOOK_NAV_HELP_BY_LABEL[tab.label];
        return (
          <div key={tab.href} className="flex items-center gap-0.5">
            <Link
              href={href}
              className={cn(
                "rounded-md border px-3 py-1.5 text-sm font-medium",
                active
                  ? "border-border-emphasis bg-muted text-foreground"
                  : "border-transparent text-muted-foreground hover:bg-accent hover:text-foreground",
              )}
            >
              {tab.label}
            </Link>
            {helpId ? <InfoDisclosure termId={helpId} className="h-8 w-8" /> : null}
          </div>
        );
      })}
    </nav>
  );
}