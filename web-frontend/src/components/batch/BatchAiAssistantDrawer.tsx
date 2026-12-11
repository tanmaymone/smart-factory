"use client";

import Link from "next/link";
import { useEffect, useRef, useState } from "react";
import { WriteCommandModal, type WriteCommandProvenance } from "@/components/WriteCommandModal";
import { Button } from "@/components/ui/button";
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogHeader,
  DialogTitle,
} from "@/components/ui/dialog";
import { MvStatusPills } from "@/components/batch/MvStatusPills";
import { Label } from "@/components/ui/label";
import { Textarea } from "@/components/ui/textarea";
import { buildBatchAiPromptChips } from "@/lib/batchAiPromptChips";
import { matchesBatchEventScope } from "@/lib/batchEventScope";
import type { BatchStreamEvent } from "@/lib/batchStreamTypes";
import {
  dismissBatchSuggestion,
  generateBatchSuggestion,
  listBatchSuggestions,
  type BatchAiApiError,
} from "@/lib/batchAiApi";
import type { AiBatchSuggestionResponse } from "@/lib/batchAiTypes";
import { subscribeTelemetryStream } from "@/lib/telemetryStreamHub";
import { resolveEntityLabels, type ResolvedEntityLabels } from "@/lib/entityLabels";
import {
  resolveWriteHandoffRow,
  writeHandoffBlockMessage,
} from "@/lib/writeHandoff";
import type { RecipePhaseResponse } from "@/lib/recipeTypes";
import type {
  CommandUpdateEvent,
  EdgeHealthState,
  LatestTagState,
  RegistryLifecycle,
  TagMapping,
  TelemetryRow,
} from "@/lib/types";

export function BatchAiAssistantDrawer({
  open,
  onOpenChange,
  siteId,
  lineId,
  batchId,
  generation,
  entityLabels = resolveEntityLabels(null),
  siteLifecycle,
  lineLifecycle,
  registry,
  liveSamples,
  edgeHealth,
  phases,
  currentPhaseId,
  lastCommandEvent,
  canOperate,
  canWrite,
}: {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  siteId: string;
  lineId: string;
  batchId: string;
  generation: number;
  entityLabels?: ResolvedEntityLabels;
  siteLifecycle?: RegistryLifecycle | null;
  lineLifecycle?: RegistryLifecycle | null;
  registry: TagMapping[];
  liveSamples: Record<string, LatestTagState>;
  edgeHealth?: EdgeHealthState | null;
  phases: RecipePhaseResponse[];
  currentPhaseId: string | null;
  lastCommandEvent: CommandUpdateEvent | null;
  canOperate: boolean;
  canWrite: boolean;
}) {
  const [prompt, setPrompt] = useState("");
  const promptChips = buildBatchAiPromptChips(phases, currentPhaseId);
  const [diagnosticOnly, setDiagnosticOnly] = useState(false);
  const [suggestions, setSuggestions] = useState<AiBatchSuggestionResponse[]>([]);
  const [drawerError, setDrawerError] = useState<BatchAiApiError | null>(null);
  const [contextIncomplete, setContextIncomplete] = useState<BatchAiApiError | null>(null);
  const [writeOpen, setWriteOpen] = useState(false);
  const [writeRow, setWriteRow] = useState<TelemetryRow | null>(null);
  const [provenance, setProvenance] = useState<WriteCommandProvenance | null>(null);
  const genRef = useRef(generation);
  genRef.current = generation;

  const loadSuggestions = (signal?: AbortSignal) => {
    void listBatchSuggestions(batchId, { status: "PENDING", page: 0, size: 20 }, signal).then(
      (page) => setSuggestions(page.items),
    );
  };

  useEffect(() => {
    if (!open) return;
    const controller = new AbortController();
    loadSuggestions(controller.signal);
    return () => controller.abort();
  }, [open, batchId, generation]);

  useEffect(() => {
    return subscribeTelemetryStream({
      onBatchEvent: (event: BatchStreamEvent) => {
        if (!matchesBatchEventScope(event, siteId, lineId, batchId)) return;
        if (event.eventType === "SUGGESTION_CREATED") {
          loadSuggestions();
        }
        if (event.eventType === "SUGGESTION_UPDATED") {
          const id = event.suggestion.suggestionId;
          setSuggestions((prev) => {
            const exists = prev.some((s) => s.id === id);
            if (!exists) {
              loadSuggestions();
              return prev;
            }
            return prev.map((s) =>
              s.id === id
                ? {
                    ...s,
                    status: event.suggestion.status,
                    guardrailStatus: event.suggestion.guardrailStatus,
                    commandId: event.suggestion.commandId,
                    reviewedBy: event.suggestion.reviewedBy,
                    dismissalReason: event.suggestion.dismissalReason,
                  }
                : s,
            );
          });
        }
      },
    });
  }, [siteId, lineId, batchId]);

  const analyze = async (opts?: { diagnosticOnly?: boolean }) => {
    setDrawerError(null);
    setContextIncomplete(null);
    try {
      await generateBatchSuggestion(batchId, {
        operatorPrompt: prompt || null,
        diagnosticOnly: opts?.diagnosticOnly ?? diagnosticOnly,
      });
      loadSuggestions();
    } catch (e) {
      const err = e as BatchAiApiError;
      if (err.code === "CONTEXT_INCOMPLETE") {
        setContextIncomplete(err);
      } else {
        setDrawerError(err);
      }
    }
  };

  const openAction = (suggestion: AiBatchSuggestionResponse, actionIndex: number) => {
    const action = suggestion.proposedActions.find((a) => a.actionIndex === actionIndex);
    if (!action || action.guardrailStatus !== "PASSED") return;
    const { row, blockReason } = resolveWriteHandoffRow({
      tagCode: action.tagCode,
      registry,
      liveSamples,
      siteLifecycle,
      lineLifecycle,
    });
    if (blockReason || !row) return;
    setWriteRow(row);
    setProvenance({
      kind: "ai",
      aiSuggestionId: suggestion.id,
      aiSuggestionActionIndex: action.actionIndex,
      proposedValue: action.proposedValue,
      defaultReason: action.rationale,
      modelId: suggestion.modelId,
    });
    setWriteOpen(true);
  };

  return (
    <Dialog open={open} onOpenChange={onOpenChange}>
      <DialogContent
        className="fixed right-0 top-0 h-full max-h-full w-[min(100%,32rem)] translate-x-0 translate-y-0 rounded-none border-l border-border"
        data-testid="ai-assistant-drawer"
      >
        <DialogHeader>
          <DialogTitle>AI Batch Assistant</DialogTitle>
          <DialogDescription>On-demand analysis — model from server audit metadata only.</DialogDescription>
        </DialogHeader>
        {drawerError ? (
          <p className="rounded border border-amber-500/40 bg-amber-500/10 p-2 text-sm text-amber-200">
            {drawerError.code}: {drawerError.message}
            <Button type="button" size="sm" className="ml-2" onClick={() => void analyze()}>
              Retry
            </Button>
          </p>
        ) : null}
        {contextIncomplete?.details?.missingMetadata ? (
          <ContextIncompleteCallout
            siteId={siteId}
            lineId={lineId}
            items={contextIncomplete.details.missingMetadata}
            diagnosticOnlySupported={contextIncomplete.details.diagnosticOnlySupported === true}
            onDiagnostic={() => void analyze({ diagnosticOnly: true })}
          />
        ) : null}
        {canOperate ? (
          <div className="space-y-2">
            <div className="flex flex-wrap gap-2">
              {promptChips.map((chip) => (
                <Button
                  key={chip.id}
                  type="button"
                  size="sm"
                  variant="secondary"
                  data-testid={`ai-prompt-chip-${chip.id}`}
                  onClick={() => setPrompt(chip.text)}
                >
                  {chip.label}
                </Button>
              ))}
            </div>
            <Label htmlFor="ai-prompt">Operator prompt (optional)</Label>
            <Textarea id="ai-prompt" rows={4} value={prompt} onChange={(e) => setPrompt(e.target.value)} />
            <label className="flex items-center gap-2 text-sm">
              <input
                type="checkbox"
                checked={diagnosticOnly}
                onChange={(e) => setDiagnosticOnly(e.target.checked)}
              />
              Diagnostic only
            </label>
            <Button type="button" onClick={() => void analyze()}>
              Analyze batch
            </Button>
          </div>
        ) : null}
        <div className="mt-4 max-h-[50vh] space-y-3 overflow-y-auto">
          {suggestions.map((s) => (
            <article key={s.id} className="rounded border border-border p-3 text-sm">
              <p className="text-compact text-muted-foreground" data-testid="ai-model-id">
                model {s.modelId} · {s.promptVersion}
              </p>
              <p>{s.summaryText}</p>
              <div className="mt-1 flex flex-wrap gap-1">
                {s.evidenceCited.map((ev) => (
                  <span key={ev} className="rounded border border-border px-1 text-compact">
                    {ev}
                  </span>
                ))}
              </div>
              <ul className="mt-2 space-y-1">
                {s.proposedActions.map((action) => {
                  const handoff = resolveWriteHandoffRow({
                    tagCode: action.tagCode,
                    registry,
                    liveSamples,
                    siteLifecycle,
                    lineLifecycle,
                  });
                  const blocked =
                    action.guardrailStatus === "BLOCKED_BY_GUARDRAIL" || handoff.blockReason;
                  return (
                    <li key={action.actionIndex} className="border-t border-border pt-1">
                      <span className="inline-flex flex-wrap items-center gap-2 font-mono text-compact">
                        {action.tagCode} → {String(action.proposedValue)}
                        <MvStatusPills
                          tagCode={action.tagCode}
                          registry={registry}
                          liveSamples={liveSamples}
                          siteLifecycle={siteLifecycle}
                          lineLifecycle={lineLifecycle}
                          edgeHealth={edgeHealth}
                        />
                      </span>
                      {action.guardrailFailureCodes.length ? (
                        <p className="text-compact text-amber-300">
                          {action.guardrailFailureCodes.join(", ")}
                        </p>
                      ) : null}
                      <Button
                        type="button"
                        size="sm"
                        className="ml-2"
                        disabled={!canWrite || Boolean(blocked)}
                        title={
                          handoff.blockReason
                            ? writeHandoffBlockMessage(handoff.blockReason, entityLabels)
                            : undefined
                        }
                        onClick={() => openAction(s, action.actionIndex)}
                      >
                        Review &amp; Apply
                      </Button>
                    </li>
                  );
                })}
              </ul>
              <Button
                type="button"
                size="sm"
                variant="secondary"
                className="mt-2"
                onClick={() =>
                  void dismissBatchSuggestion(s.id, {
                    reason: "SAFETY_CONCERN",
                    reviewNote: "Dismissed from drawer",
                  }).then(() => loadSuggestions())
                }
              >
                Dismiss
              </Button>
            </article>
          ))}
        </div>
        <WriteCommandModal
          open={writeOpen}
          onOpenChange={setWriteOpen}
          siteId={siteId}
          lineId={lineId}
          row={writeRow}
          liveRow={writeRow}
          provenance={provenance ?? undefined}
          lastCommandEvent={lastCommandEvent}
          onProvenanceConflict={() => loadSuggestions()}
        />
      </DialogContent>
    </Dialog>
  );
}

function ContextIncompleteCallout({
  siteId,
  lineId,
  items,
  diagnosticOnlySupported,
  onDiagnostic,
}: {
  siteId: string;
  lineId: string;
  items: { category: string; target: string; message: string }[];
  diagnosticOnlySupported: boolean;
  onDiagnostic: () => void;
}) {
  return (
    <div
      className="rounded border border-amber-500/40 bg-amber-500/10 p-3 text-sm"
      data-testid="context-incomplete"
    >
      <p className="font-medium text-amber-200">Context incomplete</p>
      <ul className="mt-2 list-disc pl-4">
        {items.map((item) => (
          <li key={`${item.category}-${item.target}`}>
            {item.category}: {item.target} — {item.message}
          </li>
        ))}
      </ul>
      <Link
        className="mt-2 inline-block text-cyan-400"
        href={`/recipes?siteId=${encodeURIComponent(siteId)}&lineId=${encodeURIComponent(lineId)}&tab=context`}
      >
        Complete Process Context
      </Link>
      {diagnosticOnlySupported ? (
        <Button type="button" size="sm" className="ml-2" onClick={onDiagnostic}>
          Run diagnostic-only analysis
        </Button>
      ) : null}
    </div>
  );
}