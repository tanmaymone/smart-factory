"use client";

import { collectReferencedTagCodes, predicatesByTagCode } from "@/lib/recipeReferencedTags";
import {
  metricValue,
  predicateAppearsMet,
  predicateThresholdLabel,
} from "@/lib/recipeSignalCompare";
import type { LiveSignalDto, RuleAction, RuleCondition } from "@/lib/recipeTypes";
import {
  liveSignalStatusLabel,
  liveSignalStatusTone,
} from "@/lib/recipeSignalStatusUi";
import { formatTelemetryUnit } from "@/lib/recipeTelemetryUnit";
import { StatusLedBadge } from "@/components/ui/status-led-badge";
import { cn } from "@/lib/utils";

export function RecipeLiveSignalsCard({
  condition,
  action,
  signals,
}: {
  condition: RuleCondition | null | undefined;
  action: RuleAction | null | undefined;
  signals: LiveSignalDto[];
}) {
  const tagCodes = new Set(collectReferencedTagCodes(condition));
  const target = action?.targetTagCode?.trim();
  if (target) tagCodes.add(target);
  const predicatesMap = predicatesByTagCode(condition);
  const filtered = signals.filter((s) => tagCodes.has(s.tagCode));

  return (
    <section
      data-testid="recipe-live-signals-card"
      className="rounded-lg border border-border bg-card p-3 shadow-[inset_0_1px_0_0_rgba(255,255,255,0.06)]"
    >
      <h3 className="mb-2 text-sm font-medium">Live signals</h3>
      {filtered.length === 0 ? (
        <p className="text-sm text-muted-foreground">No signals for this rule yet.</p>
      ) : (
        <ul className="space-y-3">
          {filtered.map((s) => {
            const preds = predicatesMap.get(s.tagCode) ?? [];
            const unitLabel = formatTelemetryUnit(s.unit);
            return (
              <li key={s.tagCode} className="border-t border-border pt-2 first:border-t-0 first:pt-0">
                <div className="flex items-center justify-between gap-2">
                  <span className="font-mono text-compact text-muted-foreground">{s.tagCode}</span>
                  <StatusLedBadge
                    tone={liveSignalStatusTone(s.status)}
                    className="shrink-0 font-normal normal-case"
                  >
                    {liveSignalStatusLabel(s.status)}
                  </StatusLedBadge>
                </div>
                <div className="mt-1 font-mono text-sm tabular-nums text-cyan-400">
                  {s.value != null ? s.value.toFixed(2) : "—"}
                  {unitLabel ? ` ${unitLabel}` : ""}
                </div>
                {(s.d1 != null || s.d2 != null) && (
                  <div className="text-compact text-muted-foreground">
                    {s.d1 != null ? `d1 ${s.d1.toFixed(3)}` : null}
                    {s.d1 != null && s.d2 != null ? " · " : null}
                    {s.d2 != null ? `d2 ${s.d2.toFixed(3)}` : null}
                  </div>
                )}
                {preds.length > 0 ? (
                  <ul className="mt-2 space-y-1">
                    {preds.map((p, i) => {
                      const met = predicateAppearsMet(s, p);
                      const current = metricValue(s, p.metric);
                      return (
                        <li
                          key={`${p.metric}-${p.operator}-${i}`}
                          className={cn(
                            "rounded border px-2 py-1 text-compact",
                            met === true && "border-emerald-900/40 bg-emerald-950/20",
                            met === false && "border-border bg-muted/20",
                            met == null && "border-border",
                          )}
                        >
                          <span className="text-muted-foreground">
                            {p.metric} {p.operator}{" "}
                          </span>
                          <span className="font-mono tabular-nums">{predicateThresholdLabel(p)}</span>
                          <span className="ml-2 font-mono tabular-nums text-cyan-400/80">
                            now {current != null ? current.toFixed(3) : "—"}
                          </span>
                        </li>
                      );
                    })}
                  </ul>
                ) : null}
              </li>
            );
          })}
        </ul>
      )}
    </section>
  );
}