"use client";

import { useEffect, useMemo, useState } from "react";
import { DeadbandCompatibilityWarningsCard } from "@/components/recipe/DeadbandCompatibilityWarningsCard";
import { RecipePredicateEditor } from "@/components/recipe/RecipePredicateEditor";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { StatusLedBadge } from "@/components/ui/status-led-badge";
import {
  Select,
  SelectContent,
  SelectItem,
  SelectTrigger,
  SelectValue,
} from "@/components/ui/select";
import {
  approveRecipeVersion,
  archiveRecipeVersion,
  createRecipeVersion,
  listRecipeExecutions,
  toggleRecipeLive,
  updateRecipeVersion,
  type RecipeApiError,
} from "@/lib/recipeApi";
import {
  createDefaultAction,
  createGroupCondition,
  validateDwellCooldown,
  validateRuleAction,
  validateRuleCondition,
} from "@/lib/recipeRuleAst";
import type {
  ExecutionLogItem,
  RecipeVersionDetailResponse,
  RecipeVersionStatus,
  RuleAction,
  RuleCondition,
} from "@/lib/recipeTypes";
import type { TagMapping } from "@/lib/types";
import { isRegistryLive } from "@/lib/registryLiveness";

function statusTone(status: RecipeVersionStatus): "good" | "idle" | "warn" {
  if (status === "APPROVED") return "good";
  if (status === "ARCHIVED") return "idle";
  return "warn";
}

export function RecipeVersionDetailPanel({
  version,
  siteId,
  lineId,
  tags,
  actorId,
  canWrite,
  canApprove,
  onRefresh,
}: {
  version: RecipeVersionDetailResponse;
  siteId: string;
  lineId: string;
  tags: TagMapping[];
  actorId: string;
  canWrite: boolean;
  canApprove: boolean;
  onRefresh: () => void;
}) {
  const readOnly = version.status !== "DRAFT";
  const selfApproval = version.createdBy === actorId;
  const [condition, setCondition] = useState<RuleCondition>(
    version.condition ?? createGroupCondition("ALL"),
  );
  const [action, setAction] = useState<RuleAction>(version.action ?? createDefaultAction());
  const [dwellSeconds, setDwellSeconds] = useState(version.dwellSeconds);
  const [cooldownSeconds, setCooldownSeconds] = useState(version.cooldownSeconds);
  const [actionError, setActionError] = useState<RecipeApiError | null>(null);
  const [executions, setExecutions] = useState<ExecutionLogItem[]>([]);
  const [execLoading, setExecLoading] = useState(false);
  const [busy, setBusy] = useState(false);

  useEffect(() => {
    setCondition(version.condition ?? createGroupCondition("ALL"));
    setAction(version.action ?? createDefaultAction());
    setDwellSeconds(version.dwellSeconds);
    setCooldownSeconds(version.cooldownSeconds);
  }, [version]);

  useEffect(() => {
    let cancelled = false;
    setExecLoading(true);
    void listRecipeExecutions(version.recipeId, 0, 15)
      .then((page) => {
        if (!cancelled) setExecutions(page.items);
      })
      .catch(() => {
        if (!cancelled) setExecutions([]);
      })
      .finally(() => {
        if (!cancelled) setExecLoading(false);
      });
    return () => {
      cancelled = true;
    };
  }, [version.recipeId, version.liveEpoch]);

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

  const saveDraft = async () => {
    const fieldErrors = [
      ...validateRuleCondition(condition),
      ...validateRuleAction(action),
      ...validateDwellCooldown(dwellSeconds, cooldownSeconds),
    ];
    if (fieldErrors.length > 0) {
      setActionError({
        code: "VALIDATION_FAILED",
        message: fieldErrors[0]?.message ?? "Validation failed",
        fieldErrors,
        status: 400,
      });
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
    } catch (e) {
      setActionError(e as RecipeApiError);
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

  const runNewDraft = async () => {
    setBusy(true);
    setActionError(null);
    try {
      await createRecipeVersion(version.recipeId, { cloneFromVersionId: version.id });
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
    <div className="rounded-lg border border-border bg-card p-4" data-testid="version-detail">
      <div className="flex flex-wrap items-center gap-2">
        <h2 className="text-lg font-display tracking-wide">
          v{version.versionNumber} · {version.recipeCode}
        </h2>
        <StatusLedBadge tone={statusTone(version.status)}>{version.status}</StatusLedBadge>
        {version.live ? (
          <StatusLedBadge tone="good" data-testid="recipe-live-badge">
            Live
          </StatusLedBadge>
        ) : version.notLiveReason ? (
          <span className="text-compact text-amber-400">{version.notLiveReason}</span>
        ) : null}
      </div>

      <DeadbandCompatibilityWarningsCard
        warnings={version.signalWarnings}
        siteId={siteId}
        lineId={lineId}
      />

      {actionError ? (
        <p className="mt-3 text-sm text-rose-400" role="alert">
          {actionError.message}
        </p>
      ) : null}

      <section className="mt-4 space-y-3">
        <h3 className="text-sm font-medium">Condition</h3>
        <RecipePredicateEditor
          condition={condition}
          onChange={setCondition}
          tags={numericTags}
          warnings={version.signalWarnings}
          readOnly={readOnly}
        />
      </section>

      <section className="mt-6 grid gap-3 sm:grid-cols-2">
        <div className="space-y-1 sm:col-span-2">
          <Label>Target tag</Label>
          <Select
            value={action.targetTagCode || undefined}
            onValueChange={(v) => setAction((a) => ({ ...a, targetTagCode: v }))}
            disabled={readOnly}
          >
            <SelectTrigger>
              <SelectValue placeholder="Writable numeric tag" />
            </SelectTrigger>
            <SelectContent>
              {writableNumericTags.map((t) => (
                <SelectItem key={t.id} value={t.tagCode}>
                  {t.tagCode}
                </SelectItem>
              ))}
            </SelectContent>
          </Select>
        </div>
        <div className="space-y-1">
          <Label htmlFor="target-value">Target value</Label>
          <Input
            id="target-value"
            type="number"
            value={action.targetValue}
            disabled={readOnly}
            onChange={(e) =>
              setAction((a) => ({ ...a, targetValue: Number(e.target.value) }))
            }
          />
        </div>
        <div className="space-y-1">
          <Label htmlFor="max-delta">Max delta / command</Label>
          <Input
            id="max-delta"
            type="number"
            value={action.maxDeltaPerCommand ?? ""}
            disabled={readOnly}
            placeholder="Optional"
            onChange={(e) => {
              const raw = e.target.value.trim();
              setAction((a) => ({
                ...a,
                maxDeltaPerCommand: raw === "" ? null : Number(raw),
              }));
            }}
          />
        </div>
        <div className="space-y-1">
          <Label htmlFor="dwell">Dwell (sec)</Label>
          <Input
            id="dwell"
            type="number"
            min={0}
            value={dwellSeconds}
            disabled={readOnly}
            onChange={(e) => setDwellSeconds(Number(e.target.value))}
          />
        </div>
        <div className="space-y-1">
          <Label htmlFor="cooldown">Cooldown (sec)</Label>
          <Input
            id="cooldown"
            type="number"
            min={0}
            value={cooldownSeconds}
            disabled={readOnly}
            onChange={(e) => setCooldownSeconds(Number(e.target.value))}
          />
        </div>
      </section>

      <div className="mt-6 flex flex-wrap gap-2">
        {canWrite && !readOnly ? (
          <Button type="button" size="sm" onClick={() => void saveDraft()} disabled={busy}>
            Save draft
          </Button>
        ) : null}
        {canApprove && version.status === "DRAFT" && !selfApproval ? (
          <Button type="button" size="sm" variant="secondary" onClick={() => void runApprove()} disabled={busy}>
            Approve
          </Button>
        ) : null}
        {canWrite && version.status === "APPROVED" ? (
          <>
            <Button
              type="button"
              size="sm"
              onClick={() => void runLiveToggle(!version.live)}
              disabled={busy}
            >
              {version.live ? "Not live" : "Go live"}
            </Button>
            <Button type="button" size="sm" variant="secondary" onClick={() => void runNewDraft()} disabled={busy}>
              New draft
            </Button>
            <Button type="button" size="sm" variant="secondary" onClick={() => void runArchive()} disabled={busy}>
              Archive
            </Button>
          </>
        ) : null}
        {canWrite && version.status === "ARCHIVED" ? (
          <Button type="button" size="sm" variant="secondary" onClick={() => void runNewDraft()} disabled={busy}>
            New draft from archive
          </Button>
        ) : null}
      </div>

      <section className="mt-8">
        <h3 className="mb-2 text-sm font-medium">Recent executions</h3>
        {execLoading ? (
          <p className="text-sm text-muted-foreground">Loading…</p>
        ) : executions.length === 0 ? (
          <p className="text-sm text-muted-foreground">No executions yet.</p>
        ) : (
          <div className="overflow-x-auto">
            <table className="w-full text-left text-sm">
              <thead className="text-compact text-muted-foreground">
                <tr>
                  <th className="pb-2 pr-4 font-medium">Time</th>
                  <th className="pb-2 pr-4 font-medium">Outcome</th>
                  <th className="pb-2 font-medium">Detail</th>
                </tr>
              </thead>
              <tbody>
                {executions.map((row) => (
                  <tr key={row.id} className="border-t border-border">
                    <td className="py-2 pr-4 font-mono text-compact">{row.triggeredAt}</td>
                    <td className="py-2 pr-4">{row.outcome}</td>
                    <td className="py-2 text-muted-foreground">{row.detail ?? "—"}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </section>
    </div>
  );
}