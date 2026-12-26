"use client";

import { ConnectionHealth } from "@/components/ConnectionHealth";
import { SiteLineSwitcher } from "@/components/SiteLineSwitcher";
import { UserAccountMenu } from "@/components/UserAccountMenu";
import type { SiteInfo } from "@/lib/sites";
import type { ConnectionStatus } from "@/lib/types";
import { useAuth } from "@/components/AuthProvider";
import { useConsoleStreamStatus } from "@/components/TelemetryStreamProvider";
import { HelpModeToggle } from "@/components/help/HelpModeToggle";

function ConsoleHeaderBar({
  catalog,
  siteId,
  lineId,
  onSiteChange,
  onLineChange,
  streamStatus,
  disableScope,
  showStream = true,
}: {
  catalog: SiteInfo[];
  siteId: string;
  lineId: string;
  onSiteChange: (siteId: string) => void;
  onLineChange: (lineId: string) => void;
  streamStatus: ConnectionStatus;
  disableScope?: boolean;
  showStream?: boolean;
}) {
  const { state: authState, signOut } = useAuth();

  return (
    <header className="min-h-12 shrink-0 rounded-lg border border-border bg-panel px-4 py-2 sm:flex sm:h-12 sm:items-center sm:py-0">
      <div className="flex w-full flex-wrap items-center justify-between gap-x-4 gap-y-2">
        {disableScope ? (
          <div aria-hidden className="h-8 w-48 shrink-0 rounded-lg border border-border/60 bg-card/40" />
        ) : (
          <SiteLineSwitcher
            catalog={catalog}
            siteId={siteId}
            lineId={lineId}
            onSiteChange={onSiteChange}
            onLineChange={onLineChange}
          />
        )}
        <div className="flex flex-wrap items-center gap-3 sm:ml-auto sm:shrink-0">
          <HelpModeToggle />
          {showStream ? <ConnectionHealth status={streamStatus} /> : null}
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
  showStream = true,
}: {
  catalog: SiteInfo[];
  siteId: string;
  lineId: string;
  onSiteChange: (siteId: string) => void;
  onLineChange: (lineId: string) => void;
  showStream?: boolean;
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
      showStream={showStream}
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
      showStream={false}
    />
  );
}