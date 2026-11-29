"use client";

import { ConnectionHealth } from "@/components/ConnectionHealth";
import { SiteLineSwitcher } from "@/components/SiteLineSwitcher";
import { UserAccountMenu } from "@/components/UserAccountMenu";
import type { SiteInfo } from "@/lib/sites";
import type { ConnectionStatus } from "@/lib/types";
import { useAuth } from "@/components/AuthProvider";
import { useConsoleStreamStatus } from "@/components/TelemetryStreamProvider";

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
  const { state: authState, signOut } = useAuth();

  return (
    <header className="h-12 shrink-0 rounded-lg border border-slate-800 bg-panel px-4">
      <div className="flex h-full min-w-0 items-center justify-end gap-3 overflow-x-auto overflow-y-hidden">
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