"use client";

import { useEffect, useMemo, useState } from "react";
import { ConsoleToast, useConsoleToast } from "@/components/ConsoleToast";
import { DeadbandCompatibilityWarningsCard } from "@/components/recipe/DeadbandCompatibilityWarningsCard";
import { RecipeActionReadOnly } from "@/components/recipe/RecipeActionReadOnly";
import { RecipeConditionReadOnly } from "@/components/recipe/RecipeConditionReadOnly";
import { RecipeDraftEditor } from "@/components/recipe/RecipeDraftEditor";
import { RecipeJsonPreviewPanel } from "@/components/recipe/RecipeJsonPreviewPanel";
import { RecipeRuleSummaryBanner } from "@/components/recipe/RecipeRuleSummaryBanner";
import { RecipeWorkspaceHeader } from "@/components/recipe/RecipeWorkspaceHeader";
import { InfoDisclosure } from "@/components/help/InfoDisclosure";
import {
  approveRecipeVersion,
  archiveRecipeVersion,
  toggleRecipeLive,
  updateRecipeVersion,
  type RecipeApiError,
} from "@/lib/recipeApi";
import { recipeErrorBannerText } from "@/lib/recipeErrorPresentation";
import { recipeDraftSavedNextStep } from "@/lib/recipePlainLanguage";
import {
  createDefaultAction,
  normalizeConditionForEdit,
  validateDwellCooldown,
  validateRuleAction,
  validateRuleCondition,
} from "@/lib/recipeRuleAst";
import type {
  RecipeVersionDetailResponse,
  RecipeVersionSummaryResponse,
  RuleAction,
  RuleCondition,
} from "@/lib/recipeTypes";
import type { TagMapping } from "@/lib/types";
import { isRegistryLive } from "@/lib/registryLiveness";

export function RecipeVersionDetailPanel({
  version,
  versions,
  tags,
  actorId,
  canWrite,
  canApprove,
  onRefresh,
  onSelectVersion,
}: {
  version: RecipeVersionDetailResponse;
  versions: RecipeVersionSummaryResponse[];
  tags: TagMapping[];
  actorId: string;
  canWrite: boolean;
  canApprove: boolean;
  onRefresh: () => void;
  onSelectVersion: (versionId: string) => void;
}) {
  const readOnly = version.status !== "DRAFT";
  const selfApproval = version.createdBy === actorId;
  const [condition, setCondition] = useState<RuleCondition>(() =>
    normalizeConditionForEdit(version.condition),
  );
  const [action, setAction] = useState<RuleAction>(version.action ?? createDefaultAction());
  const [dwellSeconds, setDwellSeconds] = useState(version.dwellSeconds);
  const [cooldownSeconds, setCooldownSeconds] = useState(version.cooldownSeconds);
  const [actionError, setActionError] = useState<RecipeApiError | null>(null);
  const [busy, setBusy] = useState(false);
  const [jsonOpen, setJsonOpen] = useState(false);
  const { toast, show: showToast, dismiss: dismissToast } = useConsoleToast();

  useEffect(() => {
    setCondition(normalizeConditionForEdit(version.condition));
    setAction(version.action ?? createDefaultAction());
    setDwellSeconds(version.dwellSeconds);
    setCooldownSeconds(version.cooldownSeconds);
    setActionError(null);
  }, [version]);

  const numericTags = useMemo(
    () =>
      tags.filter(
        (t) =>
          isRegistryLive({
            siteLifecycle: "ACTIVE",
            lineLifecycle: "ACTIVE",
            tagLifecycle: t.lifecycle,
          }) && (t.dataType === "FLOAT" || t.dataType === "INT"),
      ),
    [tags],
  );

  const writableNumericTags = useMemo(
    () => numericTags.filter((t) => t.writable && !t.critical),
    [numericTags],
  );

  const targetTagDataType = useMemo(() => {
    const code = action.targetTagCode?.trim();
    if (!code) return null;
    return tags.find((t) => t.tagCode === code)?.dataType ?? null;
  }, [action.targetTagCode, tags]);

  const saveDraft = async () => {
    const fieldErrors = [
      ...validateRuleCondition(condition),
      ...validateRuleAction(action),
      ...validateDwellCooldown(dwellSeconds, cooldownSeconds),
    ];
    if (fieldErrors.length > 0) {
      const message = fieldErrors[0]?.message ?? "Check condition, target tag, and timing fields.";
      showToast(`Draft not saved. ${message}`, "error");
      return;
    }
    setBusy(true);
    setActionError(null);
    try {
      await updateRecipeVersion(version.id, {
        condition,
        action,
        dwellSeconds,
        cooldownSeconds,
      });
      onRefresh();
      showToast(
        recipeDraftSavedNextStep({ canApprove, selfApproval }),
        "success",
      );
    } catch (e) {
      const err = e as RecipeApiError;
      showToast(`Draft not saved. ${err.message}`, "error");
    } finally {
      setBusy(false);
    }
  };

  const runApprove = async () => {
    setBusy(true);
    setActionError(null);
    try {
      await approveRecipeVersion(version.id);
      onRefresh();
    } catch (e) {
      setActionError(e as RecipeApiError);
    } finally {
      setBusy(false);
    }
  };

  const runArchive = async () => {
    setBusy(true);
    setActionError(null);
    try {
      await archiveRecipeVersion(version.id);
      onRefresh();
    } catch (e) {
      setActionError(e as RecipeApiError);
    } finally {
      setBusy(false);
    }
  };

  const runLiveToggle = async (live: boolean) => {
    setBusy(true);
    setActionError(null);
    try {
      await toggleRecipeLive(version.recipeId, { live });
      onRefresh();
    } catch (e) {
      setActionError(e as RecipeApiError);
    } finally {
      setBusy(false);
    }
  };

  return (
    <>
      {toast ? (
        <ConsoleToast
          message={toast.message}
          variant={toast.variant}
          onDismiss={dismissToast}
          testId="recipe-action-toast"
        />
      ) : null}
      <div
        className="rounded-lg border border-border bg-card p-4"
        data-testid="version-detail"
      >
        <RecipeWorkspaceHeader
          recipeCode={version.recipeCode}
          versionNumber={version.versionNumber}
          status={version.status}
          live={version.live}
          notLiveReason={version.notLiveReason}
          versions={versions}
          selectedVersionId={version.id}
          onSelectVersion={onSelectVersion}
          canWrite={canWrite}
          canApprove={canApprove}
          selfApproval={selfApproval}
          busy={busy}
          jsonOpen={jsonOpen}
          onJsonToggle={() => setJsonOpen((o) => !o)}
          showDraftActions={!readOnly}
          showLiveActions={version.status === "APPROVED"}
          onSaveDraft={() => void saveDraft()}
          onApprove={() => void runApprove()}
          onGoLive={() => void runLiveToggle(true)}
          onDisarm={() => void runLiveToggle(false)}
          onArchive={() => void runArchive()}
        />
        <RecipeJsonPreviewPanel open={jsonOpen} condition={version.condition} className="mt-3" />

        <DeadbandCompatibilityWarningsCard
          warnings={version.signalWarnings}
          siteId={version.siteId}
          lineId={version.lineId}
        />

        {actionError ? (
          <p className="mt-3 text-sm text-rose-400" role="alert">
            <span className="font-mono text-compact">{actionError.code}</span>{" "}
            {recipeErrorBannerText({ code: actionError.code, message: actionError.message })}
          </p>
        ) : null}

        <div className="mt-4 space-y-4">
          <RecipeRuleSummaryBanner
            condition={readOnly ? version.condition : condition}
            action={readOnly ? version.action : action}
            dwellSeconds={readOnly ? version.dwellSeconds : dwellSeconds}
            cooldownSeconds={readOnly ? version.cooldownSeconds : cooldownSeconds}
            targetTagDataType={targetTagDataType}
            muted={version.status === "ARCHIVED"}
          />

          {readOnly ? (
            <div className="space-y-4" data-testid="recipe-readonly-spec">
              <section>
                <div className="mb-2 flex items-center gap-2">
                  <h3 className="text-sm font-medium">Condition</h3>
                  <InfoDisclosure termId="recipes.condition-all-any" cue="muted" />
                </div>
                <RecipeConditionReadOnly condition={version.condition} />
              </section>
              <section>
                <h3 className="mb-2 text-sm font-medium">Write action &amp; guardrails</h3>
                <RecipeActionReadOnly
                  action={version.action}
                  dwellSeconds={version.dwellSeconds}
                  cooldownSeconds={version.cooldownSeconds}
                />
              </section>
            </div>
          ) : (
            <RecipeDraftEditor
              condition={condition}
              onConditionChange={setCondition}
              action={action}
              onActionChange={setAction}
              dwellSeconds={dwellSeconds}
              onDwellChange={setDwellSeconds}
              cooldownSeconds={cooldownSeconds}
              onCooldownChange={setCooldownSeconds}
              numericTags={numericTags}
              writableNumericTags={writableNumericTags}
              warnings={version.signalWarnings}
            />
          )}
        </div>
      </div>
    </>
  );
}