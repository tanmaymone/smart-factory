"use client";

import { useCallback, useEffect, useMemo, useState } from "react";
import { CatalogNotice } from "@/components/CatalogNotice";
import { resolveEntityLabels } from "@/lib/entityLabels";
import {
  ConsoleHeader,
  ConsoleHeaderFallback,
} from "@/components/ConsoleHeader";
import { ConsolePageTitle } from "@/components/ConsolePageTitle";
import { PageTitleWithInfo } from "@/components/help/PageTitleWithInfo";
import { CreateRecipeDraftDialog } from "@/components/recipe/CreateRecipeDraftDialog";
import { RecipeExecutionsFeed } from "@/components/recipe/RecipeExecutionsFeed";
import { RecipeLeftRail } from "@/components/recipe/RecipeLeftRail";
import { RecipeLiveSignalsCard } from "@/components/recipe/RecipeLiveSignalsCard";
import { RecipeVersionDetailPanel } from "@/components/recipe/RecipeVersionDetailPanel";
import { RecipeWorkspaceGrid } from "@/components/recipe/RecipeWorkspaceGrid";
import { useAuth } from "@/components/AuthProvider";
import { useSiteLineSelection } from "@/hooks/useSiteLineSelection";
import {
  mergeLiveSignalPatch,
  useRecipeWorkspaceStream,
} from "@/hooks/useRecipeWorkspaceStream";
import { canApproveRecipes, canReadRecipes, canWriteRecipes } from "@/lib/authPolicy";
import { consoleMountState } from "@/lib/catalogSelection";
import { primaryVersionForRecipe } from "@/lib/recipeRailFilter";
import { listRegistryTags } from "@/lib/registryApi";
import {
  fetchRecipeVersionDetail,
  listRecipes,
  type RecipeApiError,
} from "@/lib/recipeApi";
import { recipeErrorBannerText } from "@/lib/recipeErrorPresentation";
import {
  sortLineRecipes,
  sortRecipeVersionsForDisplay,
} from "@/lib/recipeListOrdering";
import { recipeTriggerSuccessToast } from "@/lib/recipePlainLanguage";
import type { LiveSignalDto, RecipeResponse, RecipeVersionDetailResponse } from "@/lib/recipeTypes";
import type { TagMapping } from "@/lib/types";
import { ConsoleToast, useConsoleToast } from "@/components/ConsoleToast";

export function RecipesConsoleFallback() {
  return (
    <div className="flex flex-col gap-4">
      <ConsoleHeaderFallback />
      <p className="text-sm text-muted-foreground">Loading recipes console…</p>
    </div>
  );
}

export function RecipesConsole() {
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
  const siteTimezone = scopeSite?.timezone?.trim() || null;
  const entityLabels = resolveEntityLabels(scopeSite);

  const [tags, setTags] = useState<TagMapping[]>([]);
  const [recipes, setRecipes] = useState<RecipeResponse[]>([]);
  const [versionDetail, setVersionDetail] = useState<RecipeVersionDetailResponse | null>(null);
  const [selectedRecipeId, setSelectedRecipeId] = useState<string | null>(null);
  const [selectedVersionId, setSelectedVersionId] = useState<string | null>(null);
  const [loadError, setLoadError] = useState<RecipeApiError | null>(null);
  const [createOpen, setCreateOpen] = useState(false);
  const [liveSignals, setLiveSignals] = useState<LiveSignalDto[]>([]);
  const [execRefreshToken, setExecRefreshToken] = useState(0);
  const [targetTagHints, setTargetTagHints] = useState<Record<string, string | null>>({});
  const { toast, show: showToast, dismiss: dismissToast } = useConsoleToast();

  const effectiveSiteId = selection.siteId;
  const effectiveLineId = selection.lineId;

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
          const tag = detail.action?.targetTagCode?.trim();
          if (tag) {
            setTargetTagHints((prev) => ({ ...prev, [recipe.id]: tag }));
          }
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

  useRecipeWorkspaceStream(effectiveSiteId, effectiveLineId, canRead && Boolean(effectiveSiteId), {
    onSignalsLoaded: setLiveSignals,
    onSignalPatch: (summaries) => {
      setLiveSignals((prev) => mergeLiveSignalPatch(prev, summaries));
    },
    onLiveChanged: () => {
      void refreshRecipes();
    },
    onCircuitTripped: () => {
      void refreshRecipes();
    },
    onExecution: (event) => {
      if (event.recipeId && event.recipeId === selectedRecipeId) {
        setExecRefreshToken((t) => t + 1);
      }
      if (
        event.recipeId === selectedRecipeId &&
        event.outcome === "AUTO_DISPATCHED"
      ) {
        const code = versionDetail?.recipeCode ?? "";
        showToast(recipeTriggerSuccessToast(code), "success");
      }
    },
  });

  const selectRecipe = useCallback(
    async (recipeId: string) => {
      const recipe = recipes.find((r) => r.id === recipeId);
      if (!recipe) return;
      const ver = primaryVersionForRecipe(recipe);
      if (!ver) return;
      setSelectedRecipeId(recipeId);
      setSelectedVersionId(ver.id);
      try {
        const detail = await fetchRecipeVersionDetail(ver.id);
        setVersionDetail(detail);
        const tag = detail.action?.targetTagCode?.trim();
        if (tag) setTargetTagHints((prev) => ({ ...prev, [recipeId]: tag }));
      } catch (e) {
        setLoadError(e as RecipeApiError);
      }
    },
    [recipes],
  );

  const selectVersion = async (versionId: string) => {
    if (!selectedRecipeId) return;
    setSelectedVersionId(versionId);
    try {
      const detail = await fetchRecipeVersionDetail(versionId);
      setVersionDetail(detail);
      const tag = detail.action?.targetTagCode?.trim();
      if (tag) setTargetTagHints((prev) => ({ ...prev, [selectedRecipeId]: tag }));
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
    <div className="flex flex-col gap-4">
      {toast ? (
        <ConsoleToast
          message={toast.message}
          variant={toast.variant}
          onDismiss={dismissToast}
          testId="recipe-stream-toast"
        />
      ) : null}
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
      <PageTitleWithInfo termId="recipes.page.title">
        <ConsolePageTitle>Recipes</ConsolePageTitle>
      </PageTitleWithInfo>
      {loadError ? (
        <p className="text-sm text-rose-400" role="alert">
          <span className="font-mono text-compact">{loadError.code}</span>{" "}
          {recipeErrorBannerText({ code: loadError.code, message: loadError.message })}
        </p>
      ) : null}
      <RecipeWorkspaceGrid
        left={
          <RecipeLeftRail
            recipes={recipes}
            selectedRecipeId={selectedRecipeId}
            targetTagHints={targetTagHints}
            canWrite={canWrite}
            onSelectRecipe={(id) => void selectRecipe(id)}
            onCreateClick={() => setCreateOpen(true)}
          />
        }
        center={
          versionDetail && selectedRecipeId ? (
            <RecipeVersionDetailPanel
              version={versionDetail}
              versions={selectedRecipeVersions}
              tags={tags}
              actorId={actorId}
              canWrite={canWrite}
              canApprove={canApprove}
              onRefresh={() => void refreshRecipes()}
              onSelectVersion={(id) => void selectVersion(id)}
            />
          ) : (
            <p className="text-sm text-muted-foreground">Select or create a recipe.</p>
          )
        }
        right={
          versionDetail && selectedRecipeId ? (
            <>
              <RecipeLiveSignalsCard
                condition={versionDetail.condition}
                action={versionDetail.action}
                signals={liveSignals}
              />
              <RecipeExecutionsFeed
                recipeId={versionDetail.recipeId}
                liveEpoch={versionDetail.liveEpoch}
                siteTimezone={siteTimezone}
                refreshToken={execRefreshToken}
              />
            </>
          ) : null
        }
      />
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
  );
}