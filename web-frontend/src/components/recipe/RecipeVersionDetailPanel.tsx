"use client";

import type React from "react";
import { useState } from "react";
import { DeadbandCompatibilityWarningsCard } from "@/components/recipe/DeadbandCompatibilityWarningsCard";
import { RecipePhaseEditorDialog } from "@/components/recipe/RecipePhaseEditorDialog";
import { RecipeRuleBuilderDialog } from "@/components/recipe/RecipeRuleBuilderDialog";
import { RecipeRulesSection } from "@/components/recipe/RecipeRulesSection";
import { Button } from "@/components/ui/button";
import { StatusLedBadge } from "@/components/ui/status-led-badge";
import { RecipeRulePromoteDialog } from "@/components/recipe/RecipeRulePromoteDialog";
import {
  approveRecipeVersion,
  archiveRecipeVersion,
  createRecipePhase,
  createRecipeRule,
  runRecipeBacktest,
  updateRecipePhase,
  updateRecipeRule,
  deleteRecipeRule,
  type RecipeApiError,
} from "@/lib/recipeApi";
import type {
  RecipePhaseRequest,
  RecipePhaseResponse,
  RecipeRuleRequest,
  RecipeRuleResponse,
  RecipeVersionDetailResponse,
  RecipeVersionStatus,
} from "@/lib/recipeTypes";
import type { TagMapping } from "@/lib/types";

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
  const [phaseOpen, setPhaseOpen] = useState(false);
  const [editingPhase, setEditingPhase] = useState<RecipePhaseResponse | null>(null);
  const [ruleOpen, setRuleOpen] = useState(false);
  const [editingRule, setEditingRule] = useState<RecipeRuleResponse | null>(null);
  const [actionError, setActionError] = useState<RecipeApiError | null>(null);
  const [promoteOpen, setPromoteOpen] = useState(false);
  const [promoteRule, setPromoteRule] = useState<RecipeRuleResponse | null>(null);
  const [backtestBatchRunId, setBacktestBatchRunId] = useState<string | null>(null);
  const [backtestReadyRuleId, setBacktestReadyRuleId] = useState<string | null>(null);
  const [deletingRuleId, setDeletingRuleId] = useState<string | null>(null);

  const savePhase = async (body: RecipePhaseRequest) => {
    try {
      if (editingPhase) {
        await updateRecipePhase(version.id, editingPhase.id, body);
      } else {
        await createRecipePhase(version.id, body);
      }
      setPhaseOpen(false);
      onRefresh();
    } catch (e) {
      setActionError(e as RecipeApiError);
    }
  };

  const saveRule = async (body: RecipeRuleRequest) => {
    try {
      if (editingRule) {
        await updateRecipeRule(version.id, editingRule.id, body);
      } else {
        await createRecipeRule(version.id, body);
      }
      setRuleOpen(false);
      onRefresh();
    } catch (e) {
      setActionError(e as RecipeApiError);
    }
  };

  return (
    <VersionPanel data-testid="version-detail">
      <div className="flex flex-wrap items-center gap-2">
        <h2 className="text-lg font-display tracking-wide">
          {version.recipeCode === "QUICK"
            ? `Quick Rules · v${version.versionNumber}`
            : `v${version.versionNumber} · ${version.recipeCode}`}
        </h2>
        <StatusLedBadge tone={statusTone(version.status)}>{version.status}</StatusLedBadge>
      </div>
      <DeadbandCompatibilityWarningsCard
        warnings={version.signalWarnings}
        siteId={siteId}
        lineId={lineId}
      />
      <section className="mt-4">
        <div className="mb-2 flex items-center justify-between">
          <h3 className="text-sm font-medium">Phases</h3>
          {canWrite && !readOnly ? (
            <Button
              type="button"
              size="sm"
              onClick={() => {
                setEditingPhase(null);
                setPhaseOpen(true);
              }}
            >
              Add phase
            </Button>
          ) : null}
        </div>
        <ul className="text-sm">
          {version.phases.map((phase) => (
            <li key={phase.id} className="border-t border-border py-2">
              {phase.sequenceOrder}. {phase.phaseCode} — {phase.name}
              {canWrite && !readOnly ? (
                <Button
                  type="button"
                  size="sm"
                  variant="ghost"
                  className="ml-2"
                  onClick={() => {
                    setEditingPhase(phase);
                    setPhaseOpen(true);
                  }}
                >
                  Edit
                </Button>
              ) : null}
            </li>
          ))}
        </ul>
      </section>
      <RecipeRulesSection
        rules={version.rules}
        readOnly={readOnly || !canWrite}
        canPromote={canWrite}
        backtestReadyRuleId={backtestReadyRuleId}
        onAdd={() => {
          setEditingRule(null);
          setRuleOpen(true);
        }}
        onEdit={(rule) => {
          setEditingRule(rule);
          setRuleOpen(true);
        }}
        onPromote={(rule) => {
          setPromoteRule(rule);
          setPromoteOpen(true);
        }}
        onBacktest={(rule) => {
          const batchRunId = window.prompt("Completed batch run ID for backtest");
          if (!batchRunId?.trim()) return;
          void runRecipeBacktest(version.id, batchRunId.trim())
            .then(() => {
              setBacktestBatchRunId(batchRunId.trim());
              setBacktestReadyRuleId(rule.id);
            })
            .catch((e) => setActionError(e as RecipeApiError));
        }}
        deletingRuleId={deletingRuleId}
        onDelete={(rule) => {
          setActionError(null);
          setDeletingRuleId(rule.id);
          void deleteRecipeRule(version.id, rule.id)
            .then(() => {
              if (backtestReadyRuleId === rule.id) {
                setBacktestReadyRuleId(null);
                setBacktestBatchRunId(null);
              }
              onRefresh();
            })
            .catch((e) => setActionError(e as RecipeApiError))
            .finally(() => setDeletingRuleId(null));
        }}
      />
      <VersionActions
        version={version}
        canWrite={canWrite}
        canApprove={canApprove}
        selfApproval={selfApproval}
        onError={setActionError}
        onRefresh={onRefresh}
      />
      {actionError ? (
        <p className="mt-2 text-sm text-rose-400" role="alert">
          {actionError.code}: {actionError.message}
        </p>
      ) : null}
      <RecipePhaseEditorDialog
        open={phaseOpen}
        phase={editingPhase}
        readOnly={readOnly}
        onOpenChange={setPhaseOpen}
        onSave={(body) => void savePhase(body)}
      />
      <RecipeRuleBuilderDialog
        open={ruleOpen}
        rule={editingRule}
        phases={version.phases}
        tags={tags}
        warnings={version.signalWarnings}
        actorId={actorId}
        readOnly={readOnly}
        onOpenChange={setRuleOpen}
        onSave={(body) => void saveRule(body)}
      />
      <RecipeRulePromoteDialog
        open={promoteOpen}
        versionId={version.id}
        rule={promoteRule}
        backtestBatchRunId={
          promoteRule && backtestReadyRuleId === promoteRule.id ? backtestBatchRunId : null
        }
        onOpenChange={setPromoteOpen}
        onPromoted={onRefresh}
      />
    </VersionPanel>
  );
}

function VersionPanel({
  children,
  ...rest
}: React.ComponentProps<"div">) {
  return (
    <div className="rounded-lg border border-border bg-card p-4" {...rest}>
      {children}
    </div>
  );
}

function VersionActions({
  version,
  canWrite,
  canApprove,
  selfApproval,
  onError,
  onRefresh,
}: {
  version: RecipeVersionDetailResponse;
  canWrite: boolean;
  canApprove: boolean;
  selfApproval: boolean;
  onError: (e: RecipeApiError) => void;
  onRefresh: () => void;
}) {
  if (version.status !== "DRAFT" && version.status !== "APPROVED") return null;
  return (
    <div className="mt-4 flex flex-wrap gap-2">
      {version.status === "DRAFT" && canApprove ? (
        <div className="flex flex-col gap-1">
          <Button
            type="button"
            disabled={selfApproval}
            title={
              selfApproval
                ? "Requires a different ONBOARDING_ADMIN than the draft creator."
                : undefined
            }
            data-testid="approve-version"
            onClick={() =>
              void approveRecipeVersion(version.id)
                .then(onRefresh)
                .catch((e) => onError(e as RecipeApiError))
            }
          >
            Approve version
          </Button>
          {selfApproval ? (
            <p className="text-sm text-muted-foreground">
              Requires a different ONBOARDING_ADMIN than the draft creator.
            </p>
          ) : null}
        </div>
      ) : null}
      {canWrite && version.status === "DRAFT" ? (
        <Button
          type="button"
          variant="secondary"
          onClick={() =>
            void archiveRecipeVersion(version.id)
              .then(onRefresh)
              .catch((e) => onError(e as RecipeApiError))
          }
        >
          Archive
        </Button>
      ) : null}
    </div>
  );
}