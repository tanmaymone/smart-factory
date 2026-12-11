"use client";

import type React from "react";
import { useCallback, useEffect, useRef, useState } from "react";
import { useRouter, useSearchParams } from "next/navigation";
import { AutomationKillSwitchBar } from "@/components/batch/AutomationKillSwitchBar";
import { RuleOutcomeList } from "@/components/batch/RuleOutcomeList";
import { BatchAiAssistantDrawer } from "@/components/batch/BatchAiAssistantDrawer";
import { BatchPhaseStepper } from "@/components/batch/BatchPhaseStepper";
import { GoldenEnvelopeChart } from "@/components/batch/GoldenEnvelopeChart";
import { LiveSignalStrip } from "@/components/batch/LiveSignalStrip";
import { PendingProposalsPanel } from "@/components/batch/PendingProposalsPanel";
import { StartBatchDialog } from "@/components/batch/StartBatchDialog";
import { CatalogNotice } from "@/components/CatalogNotice";
import {
  ConsoleHeader,
  ConsoleHeaderFallback,
} from "@/components/ConsoleHeader";
import { ConsolePageTitle } from "@/components/ConsolePageTitle";
import { EdgeHealthBanner } from "@/components/EdgeHealthBanner";
import { Button } from "@/components/ui/button";
import { useAuth } from "@/components/AuthProvider";
import { useConsoleStreamStatus } from "@/components/TelemetryStreamProvider";
import { useEdgeHealth } from "@/hooks/useEdgeHealth";
import { useSiteLineSelection } from "@/hooks/useSiteLineSelection";
import { parentsMustBeActiveMessage, resolveEntityLabels } from "@/lib/entityLabels";
import { useTelemetryStream } from "@/hooks/useTelemetryStream";
import {
  canOperateBatchAi,
  canOperateBatches,
  canReadBatchAi,
  canReadRecipes,
  canWriteAutomationPolicy,
  canWriteCommands,
} from "@/lib/authPolicy";
import { consoleMountState } from "@/lib/catalogSelection";
import {
  fetchBatchAutomationReadiness,
  fetchBatchAutomationStatus,
  fetchLineAutomationPolicy,
  fetchRecipeVersionDetail,
  getBatch,
  listBatches,
  listRecipes,
} from "@/lib/recipeApi";
import { liveSamplesFromRows } from "@/lib/liveSamplesFromRows";
import type {
  AutoControlReadinessResponse,
  BatchAutomationStatusResponse,
  BatchRunResponse,
  LineAutomationPolicyResponse,
  RecipePhaseResponse,
  RecipeResponse,
} from "@/lib/recipeTypes";
import type { ActorRole } from "@/lib/types";

export function BatchesConsoleFallback() {
  return (
    <div className="flex flex-col gap-4">
      <ConsoleHeaderFallback />
      <p className="text-sm text-muted-foreground">Loading batch cockpit…</p>
    </div>
  );
}

export function BatchesConsole() {
  const searchParams = useSearchParams();
  const router = useRouter();
  const {
    selection,
    catalog,
    replaceSelection,
    catalogLoading,
    catalogError,
    hasValidLineSelection,
    refreshCatalog,
    sites,
  } = useSiteLineSelection();
  const { state: authState } = useAuth();
  const role = authState.status === "authenticated" ? authState.user.role : null;
  const canRead = canReadRecipes(role);
  const mount = consoleMountState({ catalogLoading, catalogError, hasValidLineSelection });
  const site = sites.find((s) => s.id === selection.siteId);
  const line = site?.lines.find((l) => l.id === selection.lineId);
  const entityLabels = resolveEntityLabels(site);
  const parentsActive = site?.lifecycle === "ACTIVE" && line?.lifecycle === "ACTIVE";

  const [batches, setBatches] = useState<BatchRunResponse[]>([]);
  const [recipes, setRecipes] = useState<RecipeResponse[]>([]);
  const [selectedBatchId, setSelectedBatchId] = useState(
    searchParams.get("batchId")?.trim() ?? "",
  );
  const [startOpen, setStartOpen] = useState(false);
  const [aiOpen, setAiOpen] = useState(false);
  const loadGen = useRef(0);

  useEffect(() => {
    const gen = ++loadGen.current;
    const controller = new AbortController();
    if (!hasValidLineSelection || !canRead) return () => controller.abort();
    void listBatches(
      { siteId: selection.siteId, lineId: selection.lineId },
      controller.signal,
    ).then((page) => {
      if (loadGen.current === gen) setBatches(page.items);
    });
    void listRecipes(selection.siteId, selection.lineId, controller.signal).then((list) => {
      if (loadGen.current === gen) setRecipes(list);
    });
    return () => controller.abort();
  }, [selection.siteId, selection.lineId, hasValidLineSelection, canRead]);

  const selectBatch = (batchId: string) => {
    setSelectedBatchId(batchId);
    const params = new URLSearchParams(searchParams.toString());
    params.set("siteId", selection.siteId);
    params.set("lineId", selection.lineId);
    if (batchId) params.set("batchId", batchId);
    else params.delete("batchId");
    router.replace(`/batches?${params}`);
  };

  if (!canRead) {
    return <p className="text-sm text-rose-400">Batches require RECIPE_READ access.</p>;
  }

  return (
    <div className="flex flex-col gap-4">
      <ConsoleHeader
        catalog={catalog}
        siteId={selection.siteId}
        lineId={selection.lineId}
        onSiteChange={(siteId) => replaceSelection(siteId, selection.lineId)}
        onLineChange={(lineId) => replaceSelection(selection.siteId, lineId)}
      />
      <ConsolePageTitle>Batch cockpit</ConsolePageTitle>
      <CatalogNotice
        catalogLoading={catalogLoading}
        catalogError={catalogError}
        hasValidLineSelection={hasValidLineSelection}
        siteId={selection.siteId}
        entityLabels={entityLabels}
        onRetry={() => void refreshCatalog()}
      />
      {mount === "body" && hasValidLineSelection ? (
        <>
          <CardRow>
            <label className="text-sm" htmlFor="batch-select">
              Batch
            </label>
            <select
              id="batch-select"
              className="rounded border border-border bg-background px-2 py-1 text-sm"
              value={selectedBatchId}
              onChange={(e) => selectBatch(e.target.value)}
            >
              <option value="">Select batch…</option>
              {batches.map((b) => (
                <option key={b.id} value={b.id}>
                  {b.batchCode} ({b.status})
                </option>
              ))}
            </select>
            {canOperateBatches(role) && parentsActive ? (
              <Button type="button" size="sm" onClick={() => setStartOpen(true)}>
                Start batch
              </Button>
            ) : null}
            {canReadBatchAi(role) && selectedBatchId ? (
              <Button type="button" size="sm" variant="secondary" onClick={() => setAiOpen(true)}>
                AI Assistant
              </Button>
            ) : null}
          </CardRow>
          {parentsActive && selectedBatchId ? (
            <BatchCockpitLive
              siteId={selection.siteId}
              lineId={selection.lineId}
              batchId={selectedBatchId}
              siteLifecycle={site?.lifecycle}
              lineLifecycle={line?.lifecycle}
              entityLabels={entityLabels}
              role={role}
              generation={loadGen.current}
              aiOpen={aiOpen}
              onAiOpenChange={setAiOpen}
            />
          ) : selectedBatchId ? (
            <p className="text-sm text-muted-foreground">
              {parentsMustBeActiveMessage(entityLabels)}
            </p>
          ) : (
            <p className="text-sm text-muted-foreground">Select or start a batch.</p>
          )}
        </>
      ) : null}
      <StartBatchDialog
        open={startOpen}
        siteId={selection.siteId}
        lineId={selection.lineId}
        recipes={recipes}
        onOpenChange={setStartOpen}
        onCreated={(id) => {
          const { siteId, lineId } = selection;
          void listBatches({ siteId, lineId }).then((page) => setBatches(page.items));
          selectBatch(id);
        }}
      />
    </div>
  );
}

function CardRow({ children }: { children: React.ReactNode }) {
  return <div className="flex flex-wrap items-center gap-2">{children}</div>;
}

function BatchCockpitLive({
  siteId,
  lineId,
  batchId,
  siteLifecycle,
  lineLifecycle,
  entityLabels,
  role,
  generation,
  aiOpen,
  onAiOpenChange,
}: {
  siteId: string;
  lineId: string;
  batchId: string;
  siteLifecycle?: string;
  lineLifecycle?: string;
  entityLabels: ReturnType<typeof resolveEntityLabels>;
  role: ActorRole | null;
  generation: number;
  aiOpen: boolean;
  onAiOpenChange: (open: boolean) => void;
}) {
  const stream = useTelemetryStream(siteId, lineId);
  const consoleStatus = useConsoleStreamStatus();
  const edgeHealth = useEdgeHealth(siteId, stream.liveEdgeHealth);
  const [batch, setBatch] = useState<BatchRunResponse | null>(null);
  const [phases, setPhases] = useState<RecipePhaseResponse[]>([]);
  const [linePolicy, setLinePolicy] = useState<LineAutomationPolicyResponse | null>(null);
  const [automation, setAutomation] = useState<BatchAutomationStatusResponse | null>(null);
  const [readiness, setReadiness] = useState<AutoControlReadinessResponse | null>(null);
  const prevStream = useRef(consoleStatus);
  const resyncGen = useRef(0);

  const resync = useCallback(
    (signal?: AbortSignal) => {
      const gen = ++resyncGen.current;
      void getBatch(batchId, signal).then((b) => {
        if (resyncGen.current === gen) setBatch(b);
      });
      void fetchLineAutomationPolicy(siteId, lineId, signal).then((p) => {
        if (resyncGen.current === gen) setLinePolicy(p);
      });
      void fetchBatchAutomationStatus(batchId, signal).then((a) => {
        if (resyncGen.current === gen) setAutomation(a);
      });
      void fetchBatchAutomationReadiness(batchId, signal).then((r) => {
        if (resyncGen.current === gen) setReadiness(r);
      });
    },
    [batchId, siteId, lineId],
  );

  useEffect(() => {
    const controller = new AbortController();
    resync(controller.signal);
    void getBatch(batchId, controller.signal).then(async (b) => {
      setBatch(b);
      const detail = await fetchRecipeVersionDetail(b.recipeVersionId, controller.signal);
      setPhases(detail.phases);
    });
    return () => controller.abort();
  }, [batchId, generation, resync]);

  useEffect(() => {
    const prev = prevStream.current;
    prevStream.current = consoleStatus;
    if (prev !== "live" && consoleStatus === "live") {
      resync();
    }
  }, [consoleStatus, resync]);

  const samplesFromRows = liveSamplesFromRows(siteId, lineId, stream.rows);

  if (!batch) {
    return <p className="text-sm text-muted-foreground">Loading batch…</p>;
  }

  return (
    <div className="flex flex-col gap-4" data-testid="batch-cockpit-live">
      <EdgeHealthBanner edgeHealth={edgeHealth} />
      <BatchPhaseStepper
        batch={batch}
        phases={phases}
        canOperate={canOperateBatches(role)}
        scopeActive
        registry={stream.registry}
        liveSamples={samplesFromRows}
        siteLifecycle={siteLifecycle as never}
        lineLifecycle={lineLifecycle as never}
        edgeHealth={edgeHealth}
        onRefresh={() => resync()}
      />
      <AutomationKillSwitchBar
        siteId={siteId}
        lineId={lineId}
        batchId={batchId}
        entityLabels={entityLabels}
        linePolicy={linePolicy}
        batchAutomation={automation}
        readiness={readiness}
        canWriteLine={canWriteAutomationPolicy(role)}
        canWriteBatch={canOperateBatches(role)}
        onResync={() => resync()}
      />
      <RuleOutcomeList
        siteId={siteId}
        lineId={lineId}
        batchId={batchId}
        generation={generation}
      />
      <LiveSignalStrip
        siteId={siteId}
        lineId={lineId}
        batchId={batchId}
        generation={generation}
        edgeHealth={edgeHealth}
        onUnknownTag={() => resync()}
      />
      <GoldenEnvelopeChart
        siteId={siteId}
        lineId={lineId}
        batchId={batchId}
        recipeVersionId={batch.recipeVersionId}
        generation={generation}
      />
      <PendingProposalsPanel
        siteId={siteId}
        lineId={lineId}
        batchId={batchId}
        generation={generation}
        entityLabels={entityLabels}
        siteLifecycle={siteLifecycle as never}
        lineLifecycle={lineLifecycle as never}
        registry={stream.registry}
        liveSamples={samplesFromRows}
        edgeHealth={edgeHealth}
        lastCommandEvent={stream.lastCommandEvent}
        canWrite={canWriteCommands(role)}
      />
      <BatchAiAssistantDrawer
        open={aiOpen}
        onOpenChange={onAiOpenChange}
        siteId={siteId}
        lineId={lineId}
        batchId={batchId}
        generation={generation}
        entityLabels={entityLabels}
        siteLifecycle={siteLifecycle as never}
        lineLifecycle={lineLifecycle as never}
        registry={stream.registry}
        liveSamples={samplesFromRows}
        edgeHealth={edgeHealth}
        phases={phases}
        currentPhaseId={batch.currentPhaseId}
        lastCommandEvent={stream.lastCommandEvent}
        canOperate={canOperateBatchAi(role)}
        canWrite={canWriteCommands(role)}
      />
    </div>
  );
}