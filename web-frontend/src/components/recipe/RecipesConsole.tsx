"use client";

import { useCallback, useEffect, useMemo, useRef, useState } from "react";
import { useRouter, useSearchParams } from "next/navigation";
import { CatalogNotice } from "@/components/CatalogNotice";
import { resolveEntityLabels } from "@/lib/entityLabels";
import {
  ConsoleHeader,
  ConsoleHeaderFallback,
} from "@/components/ConsoleHeader";
import { ConsolePageTitle } from "@/components/ConsolePageTitle";
import { LineProcessProfileForm } from "@/components/recipe/LineProcessProfileForm";
import { CreateRecipeDraftDialog } from "@/components/recipe/CreateRecipeDraftDialog";
import { QuickRulesPanel } from "@/components/recipe/QuickRulesPanel";
import { RecipeVersionDetailPanel } from "@/components/recipe/RecipeVersionDetailPanel";
import { TagSemanticsPanel } from "@/components/recipe/TagSemanticsPanel";
import { Button } from "@/components/ui/button";
import { useAuth } from "@/components/AuthProvider";
import { useSiteLineSelection } from "@/hooks/useSiteLineSelection";
import {
  canApproveRecipes,
  canReadRecipes,
  canWriteRecipes,
} from "@/lib/authPolicy";
import { findQuickDraftVersionId } from "@/lib/quickRules";
import { consoleMountState } from "@/lib/catalogSelection";
import { listRegistryTags } from "@/lib/registryApi";
import {
  fetchLineProcessProfile,
  fetchRecipeDemoStatus,
  fetchRecipeVersionDetail,
  listRecipes,
  listTagSemantics,
  seedRecipeDemo,
  upsertLineProcessProfile,
  type RecipeApiError,
} from "@/lib/recipeApi";
import type {
  LineProcessProfileUpsertRequest,
  RecipeResponse,
  RecipeVersionDetailResponse,
  TagProcessSemanticsResponse,
} from "@/lib/recipeTypes";
import type { TagMapping } from "@/lib/types";

const emptyProfile = (): LineProcessProfileUpsertRequest => ({
  processType: "",
  unitOperations: null,
  utilitiesSummary: null,
  vesselConstraints: null,
  safetyNotes: null,
});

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
  const router = useRouter();
  const tab = searchParams.get("tab") === "recipes" ? "recipes" : "context";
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

  const [profile, setProfile] = useState<LineProcessProfileUpsertRequest>(emptyProfile());
  const [profileMissing, setProfileMissing] = useState(false);
  const [semantics, setSemantics] = useState<TagProcessSemanticsResponse[]>([]);
  const [tags, setTags] = useState<TagMapping[]>([]);
  const [recipes, setRecipes] = useState<RecipeResponse[]>([]);
  const [versionDetail, setVersionDetail] = useState<RecipeVersionDetailResponse | null>(null);
  const [selectedRecipeId, setSelectedRecipeId] = useState<string | null>(null);
  const [selectedVersionId, setSelectedVersionId] = useState<string | null>(null);
  const [profileError, setProfileError] = useState<RecipeApiError | null>(null);
  const [savingProfile, setSavingProfile] = useState(false);
  const [createOpen, setCreateOpen] = useState(false);
  const [demoSeedEnabled, setDemoSeedEnabled] = useState(false);
  const [demoSeedError, setDemoSeedError] = useState<RecipeApiError | null>(null);
  const [demoSeedBusy, setDemoSeedBusy] = useState(false);
  const [quickVersionDetail, setQuickVersionDetail] = useState<RecipeVersionDetailResponse | null>(
    null,
  );
  const loadGen = useRef(0);
  const selectionRef = useRef(selection);
  selectionRef.current = selection;

  const setTab = (next: "context" | "recipes") => {
    const params = new URLSearchParams(searchParams.toString());
    params.set("siteId", selection.siteId);
    params.set("lineId", selection.lineId);
    if (next === "recipes") params.set("tab", "recipes");
    else params.delete("tab");
    router.replace(`/recipes?${params}`);
  };

  const reloadContext = useCallback(
    async (signal: AbortSignal, gen: number) => {
      if (!hasValidLineSelection || !canRead) return;
      const { siteId, lineId } = selectionRef.current;
      const prof = await fetchLineProcessProfile(siteId, lineId, signal);
      if (loadGen.current !== gen) return;
      if (prof) {
        setProfile(prof);
        setProfileMissing(false);
      } else {
        setProfile(emptyProfile());
        setProfileMissing(true);
      }
      const [sem, tagList, recipeList] = await Promise.all([
        listTagSemantics(siteId, lineId, signal),
        listRegistryTags({ siteId, lineId }, signal),
        listRecipes(siteId, lineId, signal),
      ]);
      if (loadGen.current !== gen) return;
      setSemantics(sem);
      setTags(tagList);
      setRecipes(recipeList);
    },
    [hasValidLineSelection, canRead],
  );

  useEffect(() => {
    const gen = ++loadGen.current;
    const controller = new AbortController();
    setSelectedRecipeId(null);
    setSelectedVersionId(null);
    setQuickVersionDetail(null);
    void reloadContext(controller.signal, gen);
    return () => controller.abort();
  }, [reloadContext, selection.siteId, selection.lineId]);

  useEffect(() => {
    if (!selectedVersionId || !canRead) {
      setVersionDetail(null);
      return;
    }
    const gen = loadGen.current;
    const controller = new AbortController();
    void fetchRecipeVersionDetail(selectedVersionId, controller.signal)
      .then((detail) => {
        if (loadGen.current === gen) setVersionDetail(detail);
      })
      .catch(() => {
        if (loadGen.current === gen) setVersionDetail(null);
      });
    return () => controller.abort();
  }, [selectedVersionId, canRead]);

  const stageRecipes = useMemo(
    () => recipes.filter((r) => r.code !== "QUICK"),
    [recipes],
  );

  const versionOptionsForRecipe = useMemo(() => {
    if (!selectedRecipeId) return [];
    const recipe = stageRecipes.find((r) => r.id === selectedRecipeId);
    if (!recipe) return [];
    return [...recipe.versions]
      .sort((a, b) => b.versionNumber - a.versionNumber)
      .map((v) => ({
        id: v.id,
        label: `v${v.versionNumber} (${v.status})`,
      }));
  }, [stageRecipes, selectedRecipeId]);

  const applySelectedVersion = useCallback((recipeList: RecipeResponse[], versionId: string) => {
    for (const recipe of recipeList) {
      if (recipe.code === "QUICK") continue;
      if (recipe.versions.some((v) => v.id === versionId)) {
        setSelectedRecipeId(recipe.id);
        setSelectedVersionId(versionId);
        return;
      }
    }
    setSelectedVersionId(versionId);
  }, []);

  useEffect(() => {
    if (!selectedRecipeId) return;
    const recipe = stageRecipes.find((r) => r.id === selectedRecipeId);
    if (!recipe) {
      setSelectedRecipeId(null);
      setSelectedVersionId(null);
      return;
    }
    if (selectedVersionId && !recipe.versions.some((v) => v.id === selectedVersionId)) {
      setSelectedVersionId(null);
    }
  }, [stageRecipes, selectedRecipeId, selectedVersionId]);

  const writableTags = useMemo(
    () => tags.filter((t) => t.writable).map((t) => t.tagCode),
    [tags],
  );
  const sensorTags = useMemo(() => tags.map((t) => t.tagCode), [tags]);
  const quickDraftVersionId = useMemo(
    () => findQuickDraftVersionId(recipes, actorId),
    [recipes, actorId],
  );

  const loadQuickVersionDetail = useCallback(async (versionId: string) => {
    const detail = await fetchRecipeVersionDetail(versionId);
    setQuickVersionDetail(detail);
  }, []);

  const refreshVersion = () => {
    if (!selectedVersionId) return;
    const id = selectedVersionId;
    void fetchRecipeVersionDetail(id).then(setVersionDetail);
  };

  const refreshRecipeList = useCallback(async (): Promise<RecipeResponse[]> => {
    const { siteId, lineId } = selectionRef.current;
    const recipeList = await listRecipes(siteId, lineId);
    if (
      selectionRef.current.siteId === siteId &&
      selectionRef.current.lineId === lineId
    ) {
      setRecipes(recipeList);
    }
    return recipeList;
  }, []);

  useEffect(() => {
    if (!canApprove) {
      setDemoSeedEnabled(false);
      return;
    }
    const controller = new AbortController();
    void fetchRecipeDemoStatus(controller.signal)
      .then((s) => setDemoSeedEnabled(s.enabled))
      .catch(() => setDemoSeedEnabled(false));
    return () => controller.abort();
  }, [canApprove]);

  const runDemoSeed = () => {
    if (demoSeedBusy) return;
    setDemoSeedError(null);
    const { siteId, lineId } = selection;
    setDemoSeedBusy(true);
    void seedRecipeDemo(siteId, lineId)
      .then(async (result) => {
        const list = await refreshRecipeList();
        applySelectedVersion(list, result.versionId);
        if (tab !== "recipes") {
          setTab("recipes");
        }
      })
      .catch((e) => setDemoSeedError(e as RecipeApiError))
      .finally(() => setDemoSeedBusy(false));
  };

  if (!canRead) {
    return <p className="text-sm text-rose-400">Recipes require RECIPE_READ access.</p>;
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
      <ConsolePageTitle>Recipes &amp; Process Context</ConsolePageTitle>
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
          <div className="flex gap-2">
            <Button
              type="button"
              variant={tab === "context" ? "default" : "secondary"}
              onClick={() => setTab("context")}
            >
              Process Context
            </Button>
            <Button
              type="button"
              variant={tab === "recipes" ? "default" : "secondary"}
              onClick={() => setTab("recipes")}
            >
              Recipes &amp; Rules
            </Button>
          </div>
          {tab === "context" ? (
            <div className="flex flex-col gap-4">
              <LineProcessProfileForm
                profile={profile}
                notConfigured={profileMissing}
                canWrite={canWrite}
                saving={savingProfile}
                saveError={profileError}
                entityLabels={entityLabels}
                onSave={(body) => {
                  setSavingProfile(true);
                  setProfileError(null);
                  void upsertLineProcessProfile(selection.siteId, selection.lineId, body)
                    .then((saved) => {
                      setProfile(saved);
                      setProfileMissing(false);
                    })
                    .catch((e) => setProfileError(e as RecipeApiError))
                    .finally(() => setSavingProfile(false));
                }}
              />
              <TagSemanticsPanel
                siteId={selection.siteId}
                lineId={selection.lineId}
                semantics={semantics}
                tags={tags}
                canWrite={canWrite}
                onReload={() => {
                  const gen = loadGen.current;
                  void reloadContext(new AbortController().signal, gen);
                }}
              />
            </div>
          ) : (
            <div className="flex flex-col gap-4">
              <div className="flex flex-wrap items-center gap-2">
                {canWrite ? (
                  <Button type="button" size="sm" onClick={() => setCreateOpen(true)}>
                    New recipe &amp; draft v1
                  </Button>
                ) : null}
                {canApprove && demoSeedEnabled ? (
                  <Button
                    type="button"
                    size="sm"
                    variant="secondary"
                    disabled={demoSeedBusy}
                    onClick={runDemoSeed}
                  >
                    {demoSeedBusy ? "Seeding…" : "Seed commissioning preset"}
                  </Button>
                ) : null}
              </div>
              {demoSeedError ? (
                <p className="text-sm text-rose-400">
                  {demoSeedError.code}: {demoSeedError.message}
                </p>
              ) : null}
              {canWrite ? (
                <QuickRulesPanel
                  siteId={selection.siteId}
                  lineId={selection.lineId}
                  writableTags={writableTags}
                  sensorTags={sensorTags}
                  onCreated={async (created) => {
                    await refreshRecipeList();
                    await loadQuickVersionDetail(created.recipeVersionId);
                  }}
                />
              ) : null}
              {canRead && quickDraftVersionId && !quickVersionDetail ? (
                <div className="flex flex-wrap items-center gap-2">
                  <p className="text-sm text-muted-foreground">You have a Quick Rules draft in progress.</p>
                  <Button
                    type="button"
                    size="sm"
                    variant="secondary"
                    onClick={() => void loadQuickVersionDetail(quickDraftVersionId)}
                  >
                    View Quick Rules draft
                  </Button>
                </div>
              ) : null}
              {canRead && quickVersionDetail ? (
                <RecipeVersionDetailPanel
                  version={quickVersionDetail}
                  siteId={selection.siteId}
                  lineId={selection.lineId}
                  tags={tags}
                  actorId={actorId}
                  canWrite={canWrite}
                  canApprove={canApprove}
                  onRefresh={() => void loadQuickVersionDetail(quickVersionDetail.id)}
                />
              ) : null}
              <div className="flex flex-wrap items-center gap-3">
                <div className="flex flex-wrap items-center gap-2">
                  <label className="text-sm" htmlFor="recipe-select">
                    Recipe
                  </label>
                  <select
                    id="recipe-select"
                    data-testid="recipe-select"
                    className="rounded border border-border bg-background px-2 py-1 text-sm"
                    value={selectedRecipeId ?? ""}
                    onChange={(e) => {
                      setSelectedRecipeId(e.target.value || null);
                      setSelectedVersionId(null);
                    }}
                  >
                    <option value="">Select recipe…</option>
                    {stageRecipes.map((r) => (
                      <option key={r.id} value={r.id}>
                        {r.code} — {r.name}
                      </option>
                    ))}
                  </select>
                </div>
                <div className="flex flex-wrap items-center gap-2">
                  <label className="text-sm" htmlFor="version-select">
                    Recipe version
                  </label>
                  <select
                    id="version-select"
                    data-testid="version-select"
                    className="rounded border border-border bg-background px-2 py-1 text-sm disabled:opacity-50"
                    value={selectedVersionId ?? ""}
                    disabled={!selectedRecipeId || versionOptionsForRecipe.length === 0}
                    onChange={(e) => setSelectedVersionId(e.target.value || null)}
                  >
                    <option value="">
                      {selectedRecipeId ? "Select recipe version…" : "Choose a recipe first"}
                    </option>
                    {versionOptionsForRecipe.map((v) => (
                      <option key={v.id} value={v.id}>
                        {v.label}
                      </option>
                    ))}
                  </select>
                </div>
              </div>
              <CreateRecipeDraftDialog
                open={createOpen}
                onOpenChange={setCreateOpen}
                siteId={selection.siteId}
                lineId={selection.lineId}
                tags={tags}
                onCreated={async (versionId) => {
                  const list = await refreshRecipeList();
                  applySelectedVersion(list, versionId);
                }}
                onPartialSuccess={() => {
                  void refreshRecipeList();
                }}
              />
              {versionDetail ? (
                <RecipeVersionDetailPanel
                  version={versionDetail}
                  siteId={selection.siteId}
                  lineId={selection.lineId}
                  tags={tags}
                  actorId={actorId}
                  canWrite={canWrite}
                  canApprove={canApprove}
                  onRefresh={refreshVersion}
                />
              ) : (
                <p className="text-sm text-muted-foreground">Select a recipe version to edit.</p>
              )}
            </div>
          )}
        </>
      ) : null}
    </div>
  );
}