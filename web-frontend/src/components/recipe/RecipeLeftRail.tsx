"use client";

import { useMemo, useState } from "react";
import { ChevronDown, ChevronRight } from "lucide-react";
import { cn } from "@/lib/utils";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { StatusLedBadge } from "@/components/ui/status-led-badge";
import { CommandButtonWithInfo } from "@/components/help/CommandButtonWithInfo";
import {
  filterRecipesForRail,
  partitionLineRecipes,
  primaryVersionForRecipe,
  type RecipeStatusFilter,
} from "@/lib/recipeRailFilter";
import type { RecipeResponse } from "@/lib/recipeTypes";

const STATUS_FILTERS: { id: RecipeStatusFilter; label: string }[] = [
  { id: "ALL", label: "All" },
  { id: "LIVE", label: "Live" },
  { id: "DRAFT", label: "Draft" },
  { id: "APPROVED", label: "Approved" },
];

function RecipeRowButton({
  recipe,
  selected,
  targetTagHint,
  onSelect,
}: {
  recipe: RecipeResponse;
  selected: boolean;
  targetTagHint?: string | null;
  onSelect: () => void;
}) {
  const ver = primaryVersionForRecipe(recipe);
  const showVersionStatus = ver && !(recipe.live && ver.status === "APPROVED");
  return (
    <button
      type="button"
      data-testid={`recipe-rail-row-${recipe.code}`}
      className={cn(
        "flex w-full flex-col gap-0.5 rounded-md border border-transparent px-2 py-2 text-left transition-colors hover:bg-muted/40",
        selected && "border-border-emphasis bg-muted/60 ring-1 ring-border-emphasis",
      )}
      onClick={onSelect}
    >
      <span className="flex items-start justify-between gap-2">
        <span className="min-w-0 font-mono text-sm leading-snug break-all">{recipe.code}</span>
        {recipe.live ? (
          <StatusLedBadge tone="good" className="shrink-0">
            Live
          </StatusLedBadge>
        ) : null}
      </span>
      <span className="flex min-w-0 items-center gap-1.5 text-compact text-muted-foreground">
        {ver ? (
          <>
            <span className="shrink-0">v{ver.versionNumber}</span>
            {targetTagHint ? (
              <>
                <span aria-hidden>·</span>
                <span className="truncate font-mono tabular-nums">{targetTagHint}</span>
              </>
            ) : null}
            {showVersionStatus ? (
              <StatusLedBadge tone={versionTone(ver.status)} className="ml-auto shrink-0">
                {ver.status}
              </StatusLedBadge>
            ) : null}
          </>
        ) : null}
      </span>
    </button>
  );
}

function versionTone(status: string): "good" | "warn" | "idle" {
  if (status === "APPROVED") return "good";
  if (status === "ARCHIVED") return "idle";
  return "warn";
}

export function RecipeLeftRail({
  recipes,
  selectedRecipeId,
  targetTagHints,
  canWrite,
  onSelectRecipe,
  onCreateClick,
}: {
  recipes: RecipeResponse[];
  selectedRecipeId: string | null;
  targetTagHints: Record<string, string | null | undefined>;
  canWrite: boolean;
  onSelectRecipe: (recipeId: string) => void;
  onCreateClick: () => void;
}) {
  const [query, setQuery] = useState("");
  const [statusFilter, setStatusFilter] = useState<RecipeStatusFilter>("ALL");
  const [archivedOpen, setArchivedOpen] = useState(false);

  const { active, archivedOnly } = useMemo(() => partitionLineRecipes(recipes), [recipes]);
  const activeFiltered = useMemo(
    () => filterRecipesForRail(active, query, statusFilter),
    [active, query, statusFilter],
  );
  const archivedFiltered = useMemo(
    () => filterRecipesForRail(archivedOnly, query, statusFilter),
    [archivedOnly, query, statusFilter],
  );

  return (
    <aside
      data-testid="recipe-left-rail"
      className="flex flex-col gap-3 rounded-lg border border-border bg-card p-3 shadow-[inset_0_1px_0_0_rgba(255,255,255,0.06)]"
    >
      <div className="flex items-center justify-between gap-2">
        <h2 className="text-xs font-medium text-muted-foreground">Line recipes</h2>
        {canWrite ? (
          <CommandButtonWithInfo termId="recipes.create-draft">
            <Button type="button" size="sm" onClick={onCreateClick}>
              New recipe
            </Button>
          </CommandButtonWithInfo>
        ) : null}
      </div>
      <Input
        type="search"
        placeholder="Search code or name"
        value={query}
        onChange={(e) => setQuery(e.target.value)}
        className="h-8 text-sm"
        aria-label="Search recipes"
      />
      <div className="flex flex-wrap gap-1">
        {STATUS_FILTERS.map((f) => (
          <Button
            key={f.id}
            type="button"
            size="sm"
            variant={statusFilter === f.id ? "default" : "secondary"}
            className="h-7 px-2 text-compact"
            onClick={() => setStatusFilter(f.id)}
          >
            {f.label}
          </Button>
        ))}
      </div>
      <ul className="space-y-1" data-testid="recipe-rail-active-list">
        {activeFiltered.map((r) => (
          <li key={r.id}>
            <RecipeRowButton
              recipe={r}
              selected={selectedRecipeId === r.id}
              targetTagHint={targetTagHints[r.id]}
              onSelect={() => onSelectRecipe(r.id)}
            />
          </li>
        ))}
        {activeFiltered.length === 0 && archivedFiltered.length === 0 ? (
          <li className="text-sm text-muted-foreground">No recipes match.</li>
        ) : null}
        {activeFiltered.length === 0 && recipes.length === 0 ? (
          <li className="text-sm text-muted-foreground">No recipes on this line.</li>
        ) : null}
      </ul>
      {archivedOnly.length > 0 ? (
        <div className="border-t border-border pt-2">
          <button
            type="button"
            className="flex w-full items-center justify-between gap-2 text-left text-xs font-medium text-muted-foreground hover:text-foreground"
            aria-expanded={archivedOpen}
            data-testid="recipe-rail-archived-toggle"
            onClick={() => setArchivedOpen((o) => !o)}
          >
            Archived ({archivedOnly.length})
            {archivedOpen ? (
              <ChevronDown className="h-3.5 w-3.5" aria-hidden />
            ) : (
              <ChevronRight className="h-3.5 w-3.5" aria-hidden />
            )}
          </button>
          {archivedOpen ? (
            <ul className="mt-2 space-y-1" data-testid="recipe-rail-archived-list">
              {archivedFiltered.map((r) => (
                <li key={r.id}>
                  <RecipeRowButton
                    recipe={r}
                    selected={selectedRecipeId === r.id}
                    targetTagHint={targetTagHints[r.id]}
                    onSelect={() => onSelectRecipe(r.id)}
                  />
                </li>
              ))}
            </ul>
          ) : null}
        </div>
      ) : null}
    </aside>
  );
}