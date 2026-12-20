"use client";

import type { RuleAction } from "@/lib/recipeTypes";
import { maxDeltaLabel } from "@/lib/recipePlainLanguage";

function Kv({ label, value }: { label: string; value: string }) {
  return (
    <div className="min-w-0">
      <dt className="text-compact text-muted-foreground">{label}</dt>
      <dd className="font-mono text-sm tabular-nums text-foreground">{value}</dd>
    </div>
  );
}

export function RecipeActionReadOnly({
  action,
  dwellSeconds,
  cooldownSeconds,
}: {
  action: RuleAction | null | undefined;
  dwellSeconds: number;
  cooldownSeconds: number;
}) {
  const target = action?.targetTagCode?.trim() || "—";
  const value =
    action?.targetValue != null && Number.isFinite(action.targetValue)
      ? String(action.targetValue)
      : "—";
  const maxDelta =
    action?.maxDeltaPerCommand != null && action.maxDeltaPerCommand > 0
      ? String(action.maxDeltaPerCommand)
      : "—";

  return (
    <dl
      data-testid="recipe-action-readonly"
      className="grid grid-cols-2 gap-x-4 gap-y-2 rounded-md border border-border bg-background/50 px-3 py-2 sm:grid-cols-5"
    >
      <Kv label="Target tag" value={target} />
      <Kv label="Target value" value={value} />
      <Kv label="Max delta / command" value={maxDelta} />
      <Kv label="Dwell" value={`${dwellSeconds} s`} />
      <Kv label="Cooldown" value={`${cooldownSeconds} s`} />
      {action?.maxDeltaPerCommand != null ? (
        <span className="sr-only">{maxDeltaLabel(action.maxDeltaPerCommand)}</span>
      ) : null}
    </dl>
  );
}