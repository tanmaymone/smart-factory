"use client";

import { useCallback, useEffect, useState } from "react";
import { listRecipeExecutions } from "@/lib/recipeApi";
import { executionOutcomeLabel, executionOutcomeTone } from "@/lib/recipeExecutionOutcomeUi";
import { formatRecipeTriggeredAt } from "@/lib/recipeInstantDisplay";
import { skippedOutcomeLine } from "@/lib/recipePlainLanguage";
import type { ExecutionLogItem, RecipeExecutionOutcome } from "@/lib/recipeTypes";
import { StatusLedBadge } from "@/components/ui/status-led-badge";

function outcomeToStatusLedTone(
  tone: ReturnType<typeof executionOutcomeTone>,
): "good" | "warn" | "idle" | "fault" {
  return tone;
}

function compactDetailLine(row: ExecutionLogItem): string | null {
  const outcome = row.outcome as RecipeExecutionOutcome;
  const line = skippedOutcomeLine(outcome, row.detail);
  const short = line.trim();
  if (!short) return null;
  if (outcome === "AUTO_DISPATCHED" && row.commandStatus === "ACKED") return "ACKED";
  if (outcome === "SKIPPED_COOLDOWN") return "Cooldown active";
  if (short === executionOutcomeLabel(row.outcome)) return null;
  return short.length > 56 ? `${short.slice(0, 54)}…` : short;
}

export function RecipeExecutionsFeed({
  recipeId,
  liveEpoch,
  siteTimezone,
  refreshToken,
}: {
  recipeId: string;
  liveEpoch: number;
  siteTimezone: string | null;
  refreshToken: number;
}) {
  const [items, setItems] = useState<ExecutionLogItem[]>([]);
  const [loading, setLoading] = useState(false);

  const load = useCallback(() => {
    setLoading(true);
    void listRecipeExecutions(recipeId, 0, 15)
      .then((page) => setItems(page.items))
      .catch(() => setItems([]))
      .finally(() => setLoading(false));
  }, [recipeId]);

  useEffect(() => {
    load();
  }, [load, liveEpoch, refreshToken]);

  return (
    <section
      data-testid="recipe-executions-feed"
      className="rounded-lg border border-border bg-card p-3 shadow-[inset_0_1px_0_0_rgba(255,255,255,0.06)]"
    >
      <h3 className="mb-2 text-sm font-medium">Recent executions</h3>
      {loading && items.length === 0 ? (
        <p className="text-sm text-muted-foreground">Loading…</p>
      ) : items.length === 0 ? (
        <p className="text-sm text-muted-foreground">No executions yet.</p>
      ) : (
        <ul className="max-h-[min(22rem,48vh)] space-y-0 divide-y divide-border overflow-y-auto">
          {items.map((row) => {
            const ts = formatRecipeTriggeredAt(row.triggeredAt, siteTimezone);
            const tone = executionOutcomeTone(row.outcome);
            const detail = compactDetailLine(row);
            return (
              <li key={row.id} className="py-1.5 first:pt-0 last:pb-0">
                <div className="flex min-w-0 items-center gap-2">
                  <time
                    className="shrink-0 font-mono text-compact leading-tight tabular-nums text-foreground"
                    title={ts.utcTitle}
                    dateTime={row.triggeredAt}
                  >
                    {ts.label}
                  </time>
                  <StatusLedBadge
                    tone={outcomeToStatusLedTone(tone)}
                    className="shrink-0 text-compact uppercase"
                  >
                    {executionOutcomeLabel(row.outcome)}
                  </StatusLedBadge>
                  {detail ? (
                    <span
                      className="min-w-0 truncate text-compact text-muted-foreground"
                      title={detail}
                    >
                      {detail}
                    </span>
                  ) : null}
                </div>
                {ts.relative ? (
                  <p className="mt-0.5 font-mono text-xs text-muted-foreground tabular-nums">
                    {ts.relative}
                  </p>
                ) : null}
              </li>
            );
          })}
        </ul>
      )}
    </section>
  );
}