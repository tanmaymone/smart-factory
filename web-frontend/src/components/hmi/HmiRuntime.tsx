"use client";

import { useCallback, useEffect, useMemo, useRef, useState } from "react";
import Link from "next/link";
import { useRouter, useSearchParams } from "next/navigation";
import { CatalogNotice } from "@/components/CatalogNotice";
import { ConsoleHeader, ConsoleHeaderFallback } from "@/components/ConsoleHeader";
import { ConsolePageTitle } from "@/components/ConsolePageTitle";
import { PageTitleWithInfo } from "@/components/help/PageTitleWithInfo";
import { EdgeHealthBanner } from "@/components/EdgeHealthBanner";
import { TelemetryTrendSheet } from "@/components/TelemetryTrendSheet";
import { WriteCommandModal } from "@/components/WriteCommandModal";
import { HmiCanvasStage } from "@/components/hmi/HmiCanvasStage";
import { HmiElementView } from "@/components/hmi/HmiElementView";
import {
  HmiWriteFieldConfirmToast,
  type HmiWriteFieldPending,
} from "@/components/hmi/HmiWriteFieldConfirmToast";
import { canUseHmiInlineWrite } from "@/lib/hmi/hmiWriteGate";
import { HmiScreenSwitcher } from "@/components/hmi/HmiScreenSwitcher";
import { useAuth } from "@/components/AuthProvider";
import { useConsoleStreamStatus } from "@/components/TelemetryStreamProvider";
import { useEdgeHealth } from "@/hooks/useEdgeHealth";
import { useHmiSparklineSamples } from "@/hooks/useHmiSparklineSamples";
import { useSiteLineSelection } from "@/hooks/useSiteLineSelection";
import { useTelemetryStream } from "@/hooks/useTelemetryStream";
import { canWriteCommands, canWriteHmi } from "@/lib/authPolicy";
import { consoleMountState } from "@/lib/catalogSelection";
import { resolveEntityLabels } from "@/lib/entityLabels";
import { fetchHmiRuntime, listHmiScreens } from "@/lib/hmiApi";
import { HmiApiError } from "@/lib/hmiTypes";
import type {
  HmiClick,
  HmiElement,
  HmiRuntimeResponse,
  HmiTagMeta,
} from "@/lib/hmiTypes";
import type { TelemetryRow } from "@/lib/types";

function telemetryRowFromHmiTag(meta: HmiTagMeta): TelemetryRow {
  return {
    tagId: null,
    tagCode: meta.tagCode,
    description: meta.description ?? "",
    unit: meta.unit ?? "",
    deadband: null,
    registered: true,
    writable: meta.writable,
    critical: false,
    dataType: meta.dataType,
    minValue: meta.minValue,
    maxValue: meta.maxValue,
    warningLow: null,
    warningHigh: null,
    criticalLow: null,
    criticalHigh: null,
    value: null,
    quality: null,
    timestamp: null,
    severity: "NONE",
    direction: null,
    alarmFrozen: false,
    alarmValue: null,
    alarmTimestamp: null,
    observedDataType: null,
    nodeWritable: null,
    hasSample: false,
    lifecycle: meta.lifecycle,
  };
}

export function HmiRuntimeFallback() {
  return (
    <div className="flex flex-col gap-4">
      <ConsoleHeaderFallback />
      <PageTitleWithInfo termId="hmi.runtime.title">
        <ConsolePageTitle>HMI</ConsolePageTitle>
      </PageTitleWithInfo>
      <p className="text-sm text-muted-foreground">Loading…</p>
    </div>
  );
}

export function HmiRuntime() {
  const router = useRouter();
  const searchParams = useSearchParams();
  const screenParam = searchParams.get("screen")?.trim() ?? "";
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
  const streamStatus = useConsoleStreamStatus();

  const [runtime, setRuntime] = useState<HmiRuntimeResponse | null>(null);
  const [screens, setScreens] = useState<Awaited<ReturnType<typeof listHmiScreens>>>([]);
  const [loadError, setLoadError] = useState<string | null>(null);
  const loadGenRef = useRef(0);

  const stream = useTelemetryStream(selection.siteId, selection.lineId);
  const edgeHealth = useEdgeHealth(selection.siteId, stream.liveEdgeHealth);

  const [writeRow, setWriteRow] = useState<TelemetryRow | null>(null);
  const [writePreset, setWritePreset] = useState<number | null>(null);
  const [writeFieldPending, setWriteFieldPending] =
    useState<HmiWriteFieldPending | null>(null);
  const [trendTag, setTrendTag] = useState<string | null>(null);

  const { state: authState } = useAuth();
  const writesAllowed =
    authState.status === "authenticated" && canWriteCommands(authState.user.role);
  const studioLink =
    authState.status === "authenticated" && canWriteHmi(authState.user.role);

  useEffect(() => {
    if (!hasValidLineSelection) return;
    const gen = ++loadGenRef.current;
    const controller = new AbortController();
    setLoadError(null);
    void (async () => {
      try {
        const [rt, scr] = await Promise.all([
          fetchHmiRuntime(
            selection.siteId,
            selection.lineId,
            screenParam || undefined,
            controller.signal,
          ),
          listHmiScreens(selection.siteId, selection.lineId, controller.signal),
        ]);
        if (gen !== loadGenRef.current) return;
        setRuntime(rt);
        setScreens(scr);
      } catch (err) {
        if (controller.signal.aborted || gen !== loadGenRef.current) return;
        const msg =
          err instanceof HmiApiError ? err.body.message : "Failed to load HMI runtime";
        setRuntime(null);
        setLoadError(msg);
      }
    })();
    return () => controller.abort();
  }, [hasValidLineSelection, selection.siteId, selection.lineId, screenParam]);

  useEffect(() => {
    setWriteRow(null);
    setWritePreset(null);
    setTrendTag(null);
  }, [selection.siteId, selection.lineId]);

  useEffect(() => {
    setWriteRow(null);
    setWritePreset(null);
    setTrendTag(null);
  }, [screenParam]);

  const sparklineSamples = useHmiSparklineSamples({
    siteId: selection.siteId,
    lineId: selection.lineId,
    elements: runtime?.version.elements,
    rows: stream.rows,
  });

  const rowByTag = useMemo(() => {
    const m = new Map<string, TelemetryRow>();
    for (const row of stream.rows) m.set(row.tagCode, row);
    return m;
  }, [stream.rows]);

  const tagMeta = useMemo(() => {
    const m = new Map<string, HmiTagMeta>();
    for (const t of runtime?.tags ?? []) m.set(t.tagCode, t);
    return m;
  }, [runtime?.tags]);

  const setScreen = useCallback(
    (code: string) => {
      const params = new URLSearchParams(searchParams.toString());
      params.set("siteId", selection.siteId);
      params.set("lineId", selection.lineId);
      params.set("screen", code);
      router.replace(`/hmi?${params}`);
    },
    [router, searchParams, selection.siteId, selection.lineId],
  );

  const onElementClick = useCallback(
    (el: HmiElement) => {
      const click: HmiClick = el.click;
      if (click.type === "NAVIGATE_SCREEN") {
        setScreen(click.screenCode);
        return;
      }
      if (click.type === "OPEN_TAG_TREND") {
        setTrendTag(click.tagCode);
        return;
      }
      if (click.type === "OPEN_WRITE_MODAL") {
        if (
          !canUseHmiInlineWrite({
            tagCode: click.tagCode,
            rowByTag,
            writesAllowed,
            siteLifecycle: site?.lifecycle,
            lineLifecycle: line?.lifecycle,
          })
        ) {
          return;
        }
        const row = rowByTag.get(click.tagCode);
        if (!row) return;
        setWritePreset(
          click.presetValue != null && Number.isFinite(click.presetValue)
            ? click.presetValue
            : null,
        );
        setWriteRow(row);
      }
    },
    [rowByTag, writesAllowed, site?.lifecycle, line?.lifecycle, setScreen],
  );

  const onWriteFieldRequestConfirm = useCallback(
    (payload: {
      elementId: string;
      row: TelemetryRow;
      draft: HmiWriteFieldPending["draft"];
      previousValue: unknown;
      revert: () => void;
    }) => {
      if (writeFieldPending) {
        payload.revert();
        return;
      }
      setWriteFieldPending({
        elementId: payload.elementId,
        row: payload.row,
        previousValue: payload.previousValue,
        draft: payload.draft,
        revert: payload.revert,
      });
    },
    [writeFieldPending],
  );

  const liveWriteRow =
    writeRow == null ? null : (rowByTag.get(writeRow.tagCode) ?? writeRow);
  const liveWriteFieldRow =
    writeFieldPending == null
      ? null
      : (rowByTag.get(writeFieldPending.row.tagCode) ?? writeFieldPending.row);

  const liveTrendRow = useMemo(() => {
    if (trendTag == null) return null;
    const fromStream = rowByTag.get(trendTag);
    if (fromStream) return fromStream;
    const meta = tagMeta.get(trendTag);
    return meta ? telemetryRowFromHmiTag(meta) : null;
  }, [trendTag, rowByTag, tagMeta]);

  const qs = `?siteId=${encodeURIComponent(selection.siteId)}&lineId=${encodeURIComponent(selection.lineId)}`;

  return (
    <div className="flex flex-col gap-4">
      <ConsoleHeader
        catalog={catalog}
        siteId={selection.siteId}
        lineId={selection.lineId}
        onSiteChange={(siteId) => replaceSelection(siteId, selection.lineId)}
        onLineChange={(lineId) => replaceSelection(selection.siteId, lineId)}
      />
      <div className="flex flex-wrap items-center justify-between gap-2">
        <PageTitleWithInfo termId="hmi.runtime.title">
        <ConsolePageTitle>HMI</ConsolePageTitle>
      </PageTitleWithInfo>
        {runtime ? (
          <HmiScreenSwitcher
            screens={screens}
            currentScreenCode={runtime.screen.screenCode}
            onScreenCode={setScreen}
            runtimeOnlyPublished
          />
        ) : null}
      </div>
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
      {streamStatus === "at-capacity" ? (
        <p className="text-sm text-amber-400">Telemetry stream at capacity — retrying.</p>
      ) : null}
      {loadError ? (
        <div className="rounded-lg border border-border bg-card px-4 py-6 text-sm text-secondary-foreground">
          {loadError}
          {studioLink ? (
            <Link className="ml-2 text-cyan-400" href={`/hmi/studio${qs}`}>
              Open HMI Studio
            </Link>
          ) : null}
        </div>
      ) : null}
      {mount === "body" && runtime ? (
        <div data-testid="hmi-runtime-canvas">
        <HmiCanvasStage
          canvasWidth={runtime.version.canvasWidth}
          canvasHeight={runtime.version.canvasHeight}
          hasBackground={runtime.version.hasBackground}
          screenId={runtime.screen.id}
          versionId={runtime.version.id}
          backgroundRevision={runtime.version.revision}
          elements={runtime.version.elements}
          renderElement={(el) => {
            const inlineWriteGate =
              el.type === "WRITE_FIELD" &&
              canUseHmiInlineWrite({
                tagCode: el.tagCode,
                rowByTag,
                writesAllowed,
                siteLifecycle: site?.lifecycle,
                lineLifecycle: line?.lifecycle,
              });
            return (
              <HmiElementView
                el={el}
                mode="runtime"
                rowByTag={rowByTag}
                tagMeta={tagMeta}
                edgeHealth={edgeHealth}
                siteLifecycle={site?.lifecycle}
                lineLifecycle={line?.lifecycle}
                sparklineSamples={sparklineSamples}
                writeClicksEnabled={
                  el.click.type !== "OPEN_WRITE_MODAL"
                    ? true
                    : canUseHmiInlineWrite({
                        tagCode: el.click.tagCode,
                        rowByTag,
                        writesAllowed,
                        siteLifecycle: site?.lifecycle,
                        lineLifecycle: line?.lifecycle,
                      })
                }
                writeFieldEditable={el.type === "WRITE_FIELD" && inlineWriteGate}
                writeFieldCommitBlocked={writeFieldPending != null}
                onWriteFieldRequestConfirm={onWriteFieldRequestConfirm}
                onElementClick={onElementClick}
              />
            );
          }}
        />
        </div>
      ) : null}
      <HmiWriteFieldConfirmToast
        pending={writeFieldPending}
        siteId={selection.siteId}
        lineId={selection.lineId}
        liveRow={liveWriteFieldRow}
        lastCommandEvent={stream.lastCommandEvent}
        onDismiss={() => setWriteFieldPending(null)}
      />
      <WriteCommandModal
        open={writeRow != null}
        row={writeRow}
        siteId={selection.siteId}
        lineId={selection.lineId}
        liveRow={liveWriteRow}
        lastCommandEvent={stream.lastCommandEvent}
        initialTarget={writePreset}
        onOpenChange={(open) => {
          if (!open) {
            setWriteRow(null);
            setWritePreset(null);
          }
        }}
      />
      <TelemetryTrendSheet
        open={trendTag != null && liveTrendRow != null}
        onOpenChange={(open) => {
          if (!open) setTrendTag(null);
        }}
        siteId={selection.siteId}
        lineId={selection.lineId}
        lineName={line?.name ?? selection.lineId}
        row={liveTrendRow}
      />
    </div>
  );
}