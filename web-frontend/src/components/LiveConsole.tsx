"use client";

import { useCallback, useEffect, useMemo, useState } from "react";
import Link from "next/link";
import { AlarmBanner } from "@/components/AlarmBanner";
import { CatalogNotice } from "@/components/CatalogNotice";
import { EdgeHealthBanner } from "@/components/EdgeHealthBanner";
import {
  ConsoleHeader,
  ConsoleHeaderFallback,
} from "@/components/ConsoleHeader";
import { ConsolePageTitle } from "@/components/ConsolePageTitle";
import { PageTitleWithInfo } from "@/components/help/PageTitleWithInfo";
import { TelemetryTable, telemetryRowDomId } from "@/components/TelemetryTable";
import { TelemetryTrendSheet } from "@/components/TelemetryTrendSheet";
import { WriteCommandModal } from "@/components/WriteCommandModal";
import { useEdgeHealth } from "@/hooks/useEdgeHealth";
import { useTelemetryStream } from "@/hooks/useTelemetryStream";
import { useSiteLineSelection } from "@/hooks/useSiteLineSelection";
import { useAuth } from "@/components/AuthProvider";
import { canWriteCommands } from "@/lib/authPolicy";
import { consoleMountState } from "@/lib/catalogSelection";
import { resolveEntityLabels } from "@/lib/entityLabels";
import { isRegistryLive } from "@/lib/registryLiveness";
import type { EdgeHealthState, TelemetryRow } from "@/lib/types";

export function LiveConsole() {
  const {
    selection,
    catalog,
    sites,
    replaceSelection,
    catalogLoading,
    catalogError,
    hasValidLineSelection,
    refreshCatalog,
  } = useSiteLineSelection();
  const mount = consoleMountState({ catalogLoading, catalogError, hasValidLineSelection });
  const site = sites.find((entry) => entry.id === selection.siteId);
  const line = site?.lines.find((entry) => entry.id === selection.lineId);
  const entityLabels = resolveEntityLabels(site);
  const parentsActive = site?.lifecycle === "ACTIVE" && line?.lifecycle === "ACTIVE";
  const [liveEdgeHealth, setLiveEdgeHealth] = useState<EdgeHealthState | null>(
    null,
  );
  const onLiveEdgeHealth = useCallback((state: EdgeHealthState | null) => {
    setLiveEdgeHealth(state);
  }, []);
  const edgeHealth = useEdgeHealth(selection.siteId, liveEdgeHealth);
  const stream = useTelemetryStream(selection.siteId, selection.lineId);

  return (
    <div className="flex flex-col gap-4">
      <ConsoleHeader
        catalog={catalog}
        siteId={selection.siteId}
        lineId={selection.lineId}
        onSiteChange={(siteId) => replaceSelection(siteId, selection.lineId)}
        onLineChange={(lineId) => replaceSelection(selection.siteId, lineId)}
      />
      <PageTitleWithInfo termId="live.page.title">
        <ConsolePageTitle>Live Telemetry & Alarm Console</ConsolePageTitle>
      </PageTitleWithInfo>
      <CatalogNotice
        catalogLoading={catalogLoading}
        catalogError={catalogError}
        hasValidLineSelection={hasValidLineSelection}
        siteId={selection.siteId}
        entityLabels={entityLabels}
        onRetry={() => void refreshCatalog()}
      />
      {hasValidLineSelection && selection.siteId ? (
        <EdgeHealthBanner edgeHealth={edgeHealth} />
      ) : null}
      {mount === "body" && !parentsActive ? (
        <p className="rounded-lg border border-border bg-card px-4 py-6 text-sm text-secondary-foreground">
          Pending Activation.
          <Link
            className="ml-2 text-cyan-400"
            href={`/registry?siteId=${encodeURIComponent(selection.siteId)}&lineId=${encodeURIComponent(selection.lineId)}`}
          >
            Open Tag Registry
          </Link>
        </p>
      ) : null}
      {mount === "body" && parentsActive && site && line ? (
        <LiveConsoleBody
          siteId={selection.siteId}
          lineId={selection.lineId}
          lineName={line.name}
          siteLifecycle={site.lifecycle}
          lineLifecycle={line.lifecycle}
          entityLabels={entityLabels}
          edgeHealth={edgeHealth}
          stream={stream}
          onLiveEdgeHealth={onLiveEdgeHealth}
        />
      ) : null}
    </div>
  );
}

function LiveConsoleBody({
  siteId,
  lineId,
  lineName,
  siteLifecycle,
  lineLifecycle,
  entityLabels,
  edgeHealth,
  stream,
  onLiveEdgeHealth,
}: {
  siteId: string;
  lineId: string;
  lineName: string;
  siteLifecycle?: "DRAFT" | "VERIFIED" | "ACTIVE" | "ARCHIVED";
  lineLifecycle?: "DRAFT" | "VERIFIED" | "ACTIVE" | "ARCHIVED";
  entityLabels: ReturnType<typeof resolveEntityLabels>;
  edgeHealth: EdgeHealthState | null;
  stream: ReturnType<typeof useTelemetryStream>;
  onLiveEdgeHealth: (state: EdgeHealthState | null) => void;
}) {
  const [writeRow, setWriteRow] = useState<TelemetryRow | null>(null);
  const [trendRow, setTrendRow] = useState<TelemetryRow | null>(null);
  const [trendOpen, setTrendOpen] = useState(false);
  const [highlightTagCode, setHighlightTagCode] = useState<string | null>(null);
  const { state: authState } = useAuth();

  useEffect(() => {
    onLiveEdgeHealth(stream.liveEdgeHealth);
    return () => onLiveEdgeHealth(null);
  }, [stream.liveEdgeHealth, onLiveEdgeHealth]);
  const writesAllowed =
    authState.status === "authenticated" && canWriteCommands(authState.user.role);
  const rows = useMemo(
    () => stream.rows.filter((row) => isRegistryLive({
      siteLifecycle,
      lineLifecycle,
      tagLifecycle: row.lifecycle,
    })),
    [stream.rows, siteLifecycle, lineLifecycle],
  );
  const hidden = stream.rows.length - rows.length;
  const liveWriteRow =
    writeRow == null ? null : (stream.rows.find((row) => row.tagCode === writeRow.tagCode) ?? writeRow);
  const liveTrendRow =
    trendRow == null ? null : (stream.rows.find((row) => row.tagCode === trendRow.tagCode) ?? trendRow);

  const jumpToTag = useCallback((tagCode: string) => {
    const el = document.getElementById(telemetryRowDomId(tagCode));
    el?.scrollIntoView({ behavior: "smooth", block: "center" });
    setHighlightTagCode(tagCode);
    window.setTimeout(() => setHighlightTagCode(null), 2500);
  }, []);

  return (
    <>
      {hidden > 0 ? <p className="text-xs text-muted-foreground">{hidden} tags not activated</p> : null}
      <AlarmBanner alarms={stream.alarms} onJumpToTag={jumpToTag} />
      <TelemetryTable
        rows={rows}
        siteLifecycle={siteLifecycle}
        lineLifecycle={lineLifecycle}
        entityLabels={entityLabels}
        edgeHealth={edgeHealth}
        showWriteColumn={writesAllowed}
        highlightTagCode={highlightTagCode}
        isWriteEnabled={(row) =>
          writesAllowed &&
          isRegistryLive({ siteLifecycle, lineLifecycle, tagLifecycle: row.lifecycle })}
        onWrite={writesAllowed ? setWriteRow : undefined}
        onRowOpenTrend={(row) => {
          setTrendRow(row);
          setTrendOpen(true);
        }}
      />
      <TelemetryTrendSheet
        open={trendOpen}
        onOpenChange={(open) => {
          setTrendOpen(open);
          if (!open) {
            setTrendRow(null);
          }
        }}
        siteId={siteId}
        lineId={lineId}
        lineName={lineName}
        row={liveTrendRow}
      />
      <WriteCommandModal
        open={writeRow != null}
        row={writeRow}
        siteId={siteId}
        lineId={lineId}
        liveRow={liveWriteRow}
        lastCommandEvent={stream.lastCommandEvent}
        onOpenChange={(open) => { if (!open) setWriteRow(null); }}
      />
    </>
  );
}

export function LiveConsoleFallback() {
  return (
    <div className="flex flex-col gap-4">
      <ConsoleHeaderFallback />
      <PageTitleWithInfo termId="live.page.title">
        <ConsolePageTitle>Live Telemetry & Alarm Console</ConsolePageTitle>
      </PageTitleWithInfo>
      <div className="rounded-lg border border-border bg-card px-4 py-8 text-center text-sm text-muted-foreground">
        Connecting to control plane…
      </div>
    </div>
  );
}
