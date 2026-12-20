"use client";

import { useCallback, useEffect, useMemo, useState } from "react";
import { ChevronDown, ChevronRight } from "lucide-react";
import { cn } from "@/lib/utils";
import { useSearchParams } from "next/navigation";
import { CatalogNotice } from "@/components/CatalogNotice";
import { resolveEntityLabels } from "@/lib/entityLabels";
import {
  ConsoleHeader,
  ConsoleHeaderFallback,
} from "@/components/ConsoleHeader";
import { ConsolePageTitle } from "@/components/ConsolePageTitle";
import { CommandButtonWithInfo } from "@/components/help/CommandButtonWithInfo";
import { HelpDisclosureCueProvider } from "@/components/help/HelpDisclosureCue";
import { PageTitleWithInfo } from "@/components/help/PageTitleWithInfo";
import { CreateRecipeDraftDialog } from "@/components/recipe/CreateRecipeDraftDialog";
import { RecipeVersionDetailPanel } from "@/components/recipe/RecipeVersionDetailPanel";
import { Button } from "@/components/ui/button";
import { StatusLedBadge } from "@/components/ui/status-led-badge";
import { useAuth } from "@/components/AuthProvider";
import { useSiteLineSelection } from "@/hooks/useSiteLineSelection";
import { canApproveRecipes, canReadRecipes, canWriteRecipes } from "@/lib/authPolicy";
import { consoleMountState } from "@/lib/catalogSelection";
import { listRegistryTags } from "@/lib/registryApi";
import {
  fetchLiveRecipeSignals,
  fetchRecipeVersionDetail,
  listRecipes,
  type RecipeApiError,
} from "@/lib/recipeApi";
import {
  isArchivedLineRecipe,
  sortLineRecipes,
  sortRecipeVersionsForDisplay,
} from "@/lib/recipeListOrdering";
import type { LiveSignalDto, RecipeResponse, RecipeVersionDetailResponse } from "@/lib/recipeTypes";
import { subscribeTelemetryStream } from "@/lib/telemetryStreamHub";
import type { TagMapping } from "@/lib/types";

export function RecipesConsoleFallback() {
  return (
    <div className="flex flex-col gap-4">
      <ConsoleHeaderFallback />
      <p className="text-sm text-muted-foreground">Loading recipes console…</p>
    </div>
  );
}

export function RecipesConsole() {
  const searchParams = useSearchParams();
  const siteId = searchParams.get("siteId") ?? "";
  const lineId = searchParams.get("lineId") ?? "";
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
  const actorId = authState.status === "authenticated" ? authState.user.actorId : "";
  const canRead = canReadRecipes(role);
  const canWrite = canWriteRecipes(role);
  const canApprove = canApproveRecipes(role);
  const mount = consoleMountState({ catalogLoading, catalogError, hasValidLineSelection });
  const scopeSite = sites.find((entry) => entry.id === selection.siteId);
  const entityLabels = resolveEntityLabels(scopeSite);

  const [tags, setTags] = useState<TagMapping[]>([]);
  const [recipes, setRecipes] = useState<RecipeResponse[]>([]);
  const [versionDetail, setVersionDetail] = useState<RecipeVersionDetailResponse | null>(null);
  const [selectedRecipeId, setSelectedRecipeId] = useState<string | null>(null);
  const [selectedVersionId, setSelectedVersionId] = useState<string | null>(null);
  const [loadError, setLoadError] = useState<RecipeApiError | null>(null);
  const [createOpen, setCreateOpen] = useState(false);
  const [liveSignals, setLiveSignals] = useState<LiveSignalDto[]>([]);
  const [lineRecipesExpanded, setLineRecipesExpanded] = useState(true);

  const effectiveSiteId = selection.siteId || siteId;
  const effectiveLineId = selection.lineId || lineId;
  const lineRecipesForSidebar = useMemo(() => sortLineRecipes(recipes), [recipes]);
  const selectedRecipeVersions = useMemo(() => {
    const versions = recipes.find((r) => r.id === selectedRecipeId)?.versions ?? [];
    return sortRecipeVersionsForDisplay(versions);
  }, [recipes, selectedRecipeId]);

  const refreshRecipes = useCallback(
    async (focus?: { recipeId: string; versionId: string }) => {
      if (!effectiveSiteId || !effectiveLineId) return;
      setLoadError(null);
      try {
        const list = await listRecipes(effectiveSiteId, effectiveLineId);
        setRecipes(list);
        if (list.length === 0) {
          setSelectedRecipeId(null);
          setSelectedVersionId(null);
          setVersionDetail(null);
          return;
        }
        const recipe =
          (focus ? list.find((r) => r.id === focus.recipeId) : null) ??
          list.find((r) => r.id === selectedRecipeId) ??
          list.find((r) => r.live) ??
          sortLineRecipes(list)[0];
        setSelectedRecipeId(recipe.id);
        const versionId =
          (focus?.versionId &&
          recipe.versions.some((v) => v.id === focus.versionId)
            ? focus.versionId
            : null) ??
          (selectedVersionId && recipe.versions.some((v) => v.id === selectedVersionId)
            ? selectedVersionId
            : null) ??
          recipe.versions.find((v) => v.status === "DRAFT")?.id ??
          recipe.versions.find((v) => v.status === "APPROVED")?.id ??
          recipe.versions[0]?.id;
        if (versionId) {
          setSelectedVersionId(versionId);
          const detail = await fetchRecipeVersionDetail(versionId);
          setVersionDetail(detail);
        }
      } catch (e) {
        setLoadError(e as RecipeApiError);
      }
    },
    [effectiveSiteId, effectiveLineId, selectedRecipeId, selectedVersionId],
  );

  useEffect(() => {
    if (!effectiveSiteId || !effectiveLineId || !canRead) return;
    void listRegistryTags({ siteId: effectiveSiteId, lineId: effectiveLineId })
      .then(setTags)
      .catch(() => setTags([]));
    void refreshRecipes();
  }, [effectiveSiteId, effectiveLineId, canRead, refreshRecipes]);

  useEffect(() => {
    if (!effectiveSiteId || !effectiveLineId) return;
  const loadSignals = () => {
      void fetchLiveRecipeSignals(effectiveSiteId, effectiveLineId)
        .then((r) => setLiveSignals(r.signals))
        .catch(() => setLiveSignals([]));
    };
    loadSignals();
    const unsub = subscribeTelemetryStream({
      onRecipeEvent: (event) => {
        if (event.eventType === "SIGNAL_UPDATE" && event.signals?.length) {
          setLiveSignals(
            event.signals.map((s) => ({
              tagCode: s.tagCode,
              unit: null,
              status: s.status,
              value: s.value,
              d1: s.d1,
              d2: s.d2,
              r2: s.r2,
              sampleCount: s.sampleCount,
              windowSec: s.windowSec,
              valid: s.valid,
              lastSampleAt: null,
              resetReason: s.resetReason,
            })),
          );
        }
        if (
          event.eventType === "LIVE_CHANGED" ||
          event.eventType === "CIRCUIT_TRIPPED" ||
          event.eventType === "INTERVENTION_REQUIRED"
        ) {
          void refreshRecipes();
        }
      },
    });
    const timer = setInterval(loadSignals, 5000);
    return () => {
      clearInterval(timer);
      unsub();
    };
  }, [effectiveSiteId, effectiveLineId, refreshRecipes]);

  const selectVersion = async (recipeId: string, versionId: string) => {
    setSelectedRecipeId(recipeId);
    setSelectedVersionId(versionId);
    try {
      const detail = await fetchRecipeVersionDetail(versionId);
      setVersionDetail(detail);
    } catch (e) {
      setLoadError(e as RecipeApiError);
    }
  };

  if (!canRead) {
    return (
      <p className="text-sm text-muted-foreground">Sign in with recipe read access.</p>
    );
  }

  if (mount !== "body") {
    return <RecipesConsoleFallback />;
  }

  return (
    <HelpDisclosureCueProvider cue="muted">
      <div className="flex flex-col gap-4">
      {catalogLoading ? (
        <ConsoleHeaderFallback />
      ) : (
        <ConsoleHeader
          catalog={catalog}
          siteId={selection.siteId}
          lineId={selection.lineId}
          onSiteChange={(nextSiteId) => replaceSelection(nextSiteId, selection.lineId)}
          onLineChange={(nextLineId) => replaceSelection(selection.siteId, nextLineId)}
          showStream
        />
      )}
      <CatalogNotice
        catalogLoading={catalogLoading}
        catalogError={catalogError}
        hasValidLineSelection={hasValidLineSelection}
        siteId={selection.siteId}
        entityLabels={entityLabels}
        onRetry={() => void refreshCatalog()}
      />
      <div className="flex flex-wrap items-center justify-between gap-2">
        <PageTitleWithInfo termId="recipes.page.title">
          <ConsolePageTitle>Recipes</ConsolePageTitle>
        </PageTitleWithInfo>
        {canWrite ? (
          <CommandButtonWithInfo termId="recipes.create-draft">
            <Button type="button" size="sm" onClick={() => setCreateOpen(true)}>
              New recipe
            </Button>
          </CommandButtonWithInfo>
        ) : null}
      </div>
      {loadError ? (
        <p className="text-sm text-rose-400" role="alert">
          {loadError.message}
        </p>
      ) : null}
      <div
        className={cn(
          "grid gap-4",
          lineRecipesExpanded ? "lg:grid-cols-[16rem_1fr]" : "lg:grid-cols-[auto_1fr]",
        )}
      >
        <aside
          data-testid="line-recipes-aside"
          className={cn(
            "rounded-lg border border-border bg-card shadow-[inset_0_1px_0_0_rgba(255,255,255,0.06)]",
            lineRecipesExpanded ? "p-3" : "flex w-10 shrink-0 items-start justify-center p-2",
          )}
        >
          {lineRecipesExpanded ? (
            <>
              <button
                type="button"
                className="mb-2 flex w-full items-center justify-between gap-2 text-left text-xs font-medium text-muted-foreground hover:text-foreground"
                aria-expanded
                aria-controls="line-recipes-list"
                onClick={() => setLineRecipesExpanded(false)}
              >
                Line recipes
                <ChevronDown className="h-3.5 w-3.5 shrink-0" aria-hidden />
              </button>
              <ul id="line-recipes-list" className="space-y-1">
                {lineRecipesForSidebar.map((r) => (
                  <li key={r.id}>
                    <button
                      type="button"
                      className={cn(
                        "flex w-full items-center justify-between gap-2 rounded-md px-2 py-1.5 text-left text-sm hover:bg-muted/40",
                        selectedRecipeId === r.id && "bg-muted/60",
                        isArchivedLineRecipe(r) && "text-muted-foreground",
                      )}
                      onClick={() => {
                        const ordered = sortRecipeVersionsForDisplay(r.versions);
                        const ver =
                          ordered.find((v) => v.status === "DRAFT") ??
                          ordered.find((v) => v.status === "APPROVED") ??
                          ordered[0];
                        if (ver) void selectVersion(r.id, ver.id);
                      }}
                    >
                      <span className="truncate font-mono text-compact">{r.code}</span>
                      {r.live ? (
                        <StatusLedBadge tone="good">Live</StatusLedBadge>
                      ) : isArchivedLineRecipe(r) ? (
                        <StatusLedBadge tone="idle">Archived</StatusLedBadge>
                      ) : null}
                    </button>
                  </li>
                ))}
                {recipes.length === 0 ? (
                  <li className="text-sm text-muted-foreground">No recipes on this line.</li>
                ) : null}
              </ul>
            </>
          ) : (
            <button
              type="button"
              className="flex size-8 items-center justify-center rounded-md text-muted-foreground hover:bg-muted/40 hover:text-foreground"
              aria-expanded={false}
              aria-controls="line-recipes-list"
              aria-label="Expand line recipes"
              title="Expand line recipes"
              onClick={() => setLineRecipesExpanded(true)}
            >
              <ChevronRight className="h-4 w-4" aria-hidden />
            </button>
          )}
        </aside>
        <div className="space-y-4">
          {versionDetail && selectedRecipeId ? (
            <>
              <div className="flex flex-wrap gap-2">
                {selectedRecipeVersions.map((v) => (
                  <Button
                    key={v.id}
                    type="button"
                    size="sm"
                    variant={selectedVersionId === v.id ? "default" : "secondary"}
                    onClick={() => void selectVersion(selectedRecipeId, v.id)}
                  >
                    v{v.versionNumber} {v.status}
                  </Button>
                ))}
              </div>
              {liveSignals.length > 0 ? (
                <div
                  className="flex flex-wrap gap-3 rounded-lg border border-border bg-card p-3 font-mono text-compact tabular-nums"
                  data-testid="live-signal-strip"
                >
                  {liveSignals.map((s) => (
                    <div key={s.tagCode} className="min-w-[10rem]">
                      <div className="text-muted-foreground">{s.tagCode}</div>
                      <div className="text-cyan-400">
                        {s.value != null ? s.value.toFixed(2) : "—"}
                        {s.d1 != null ? ` · d1 ${s.d1.toFixed(3)}` : ""}
                        {s.d2 != null ? ` · d2 ${s.d2.toFixed(3)}` : ""}
                      </div>
                    </div>
                  ))}
                </div>
              ) : null}
              <RecipeVersionDetailPanel
                version={versionDetail}
                siteId={effectiveSiteId}
                lineId={effectiveLineId}
                tags={tags}
                actorId={actorId}
                canWrite={canWrite}
                canApprove={canApprove}
                onRefresh={() => void refreshRecipes()}
              />
            </>
          ) : (
            <p className="text-sm text-muted-foreground">Select or create a recipe.</p>
          )}
        </div>
      </div>
      <CreateRecipeDraftDialog
        open={createOpen}
        onOpenChange={setCreateOpen}
        siteId={effectiveSiteId}
        lineId={effectiveLineId}
        onCreated={async (recipeId, versionId) => {
          await refreshRecipes({ recipeId, versionId });
        }}
      />
      </div>
    </HelpDisclosureCueProvider>
  );
}