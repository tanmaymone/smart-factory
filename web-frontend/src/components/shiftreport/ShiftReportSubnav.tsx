"use client";

import Link from "next/link";
import { usePathname, useSearchParams } from "next/navigation";
import { cn } from "@/lib/utils";

const TABS = [
  { href: "/shift-reports", label: "Schedules" },
  { href: "/shift-reports/runs", label: "Runs" },
] as const;

export function ShiftReportSubnav() {
  const pathname = usePathname();
  const searchParams = useSearchParams();
  const siteId = searchParams.get("siteId") ?? "";
  const lineId = searchParams.get("lineId") ?? "";
  const qs = siteId && lineId ? `?siteId=${encodeURIComponent(siteId)}&lineId=${encodeURIComponent(lineId)}` : "";

  return (
    <nav className="flex flex-wrap gap-2 border-b border-border pb-3">
      {TABS.map((tab) => {
        const href = `${tab.href}${qs}`;
        const active =
          tab.href === "/shift-reports"
            ? pathname === "/shift-reports"
            : pathname.startsWith("/shift-reports/runs");
        return (
          <Link
            key={tab.href}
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
        );
      })}
    </nav>
  );
}