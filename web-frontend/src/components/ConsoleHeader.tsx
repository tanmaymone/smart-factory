"use client";

import { BrandLogo } from "@/components/BrandLogo";
import Link from "next/link";
import { usePathname } from "next/navigation";
import { ConnectionHealth } from "@/components/ConnectionHealth";
import { SiteLineSwitcher } from "@/components/SiteLineSwitcher";
import { UserAccountMenu } from "@/components/UserAccountMenu";
import type { SiteInfo } from "@/lib/sites";
import type { ConnectionStatus } from "@/lib/types";
import { useAuth } from "@/components/AuthProvider";
import { useConsoleStreamStatus } from "@/components/TelemetryStreamProvider";
import { cn } from "@/lib/utils";

const NAV = [
  { href: "/", label: "Live" },
  { href: "/audit", label: "Audit" },
  { href: "/registry", label: "Registry" },
  { href: "/onboarding", label: "Onboarding" },
] as const;

function ConsoleHeaderBar({
  catalog,
  siteId,
  lineId,
  onSiteChange,
  onLineChange,
  streamStatus,
  disableScope,
}: {
  catalog: SiteInfo[];
  siteId: string;
  lineId: string;
  onSiteChange: (siteId: string) => void;
  onLineChange: (lineId: string) => void;
  streamStatus: ConnectionStatus;
  disableScope?: boolean;
}) {
  const pathname = usePathname();
  const { state: authState, signOut } = useAuth();
  const qs = `?siteId=${encodeURIComponent(siteId)}&lineId=${encodeURIComponent(lineId)}`;

  return (
    <header className="h-14 shrink-0 rounded-lg border border-slate-800 bg-slate-900/90 px-4 backdrop-blur">
      <div className="flex h-full items-center justify-between gap-4 overflow-x-auto">
        <div className="flex shrink-0 items-center gap-6">
          <Link
            href={`/${qs}`}
            className="flex items-center gap-2.5 whitespace-nowrap"
          >
            <BrandLogo priority className="h-6 w-6" />
            <span className="text-sm font-semibold tracking-wide text-slate-100">
              SMART FACTORY
            </span>
          </Link>
          <nav className="flex shrink-0 items-center gap-1 rounded-lg border border-slate-800 bg-slate-950/60 p-1">
            {NAV.map((item) => {
              const active =
                item.href === "/"
                  ? pathname === "/"
                  : pathname.startsWith(item.href);
              return (
                <Link
                  key={item.href}
                  href={`${item.href}${qs}`}
                  className={cn(
                    "rounded-md px-3 py-1 text-xs font-medium uppercase tracking-wide whitespace-nowrap transition-colors",
                    active
                      ? "bg-slate-800 text-cyan-400"
                      : "text-slate-400 hover:text-slate-200",
                  )}
                >
                  {item.label}
                </Link>
              );
            })}
          </nav>
        </div>

        <div className="flex shrink-0 items-center gap-3">
          {disableScope ? (
            <div
              aria-hidden
              className="h-9 w-[17rem] shrink-0 rounded-lg border border-slate-800/60 bg-slate-900/40"
            />
          ) : (
            <SiteLineSwitcher
              catalog={catalog}
              siteId={siteId}
              lineId={lineId}
              onSiteChange={onSiteChange}
              onLineChange={onLineChange}
            />
          )}
          <ConnectionHealth status={streamStatus} />
          {authState.status === "authenticated" ? (
            <UserAccountMenu
              displayName={authState.user.displayName}
              role={authState.user.role}
              onSignOut={signOut}
            />
          ) : null}
        </div>
      </div>
    </header>
  );
}

export function ConsoleHeader({
  catalog,
  siteId,
  lineId,
  onSiteChange,
  onLineChange,
}: {
  catalog: SiteInfo[];
  siteId: string;
  lineId: string;
  onSiteChange: (siteId: string) => void;
  onLineChange: (lineId: string) => void;
}) {
  const streamStatus = useConsoleStreamStatus();
  return (
    <ConsoleHeaderBar
      catalog={catalog}
      siteId={siteId}
      lineId={lineId}
      onSiteChange={onSiteChange}
      onLineChange={onLineChange}
      streamStatus={streamStatus}
    />
  );
}

export function ConsoleHeaderFallback({
  status = "connecting",
}: {
  status?: ConnectionStatus;
}) {
  return (
    <ConsoleHeaderBar
      catalog={[]}
      siteId=""
      lineId=""
      onSiteChange={() => {}}
      onLineChange={() => {}}
      streamStatus={status}
      disableScope
    />
  );
}