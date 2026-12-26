"use client";

import type { RuleCondition } from "@/lib/recipeTypes";
import { cn } from "@/lib/utils";

export function RecipeJsonPreviewPanel({
  open,
  condition,
  className,
}: {
  open: boolean;
  condition: RuleCondition | null | undefined;
  className?: string;
}) {
  if (!open) return null;
  return (
    <pre
      data-testid="recipe-json-preview"
      className={cn(
        "max-h-64 overflow-auto rounded-md border border-border bg-background p-3 font-mono text-compact tabular-nums text-muted-foreground",
        className,
      )}
    >
      {JSON.stringify(condition, null, 2)}
    </pre>
  );
}