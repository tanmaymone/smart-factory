"use client";

import { PreCutoverChecklistItemRow } from "@/components/onboarding/PreCutoverChecklistItemRow";
import { Button } from "@/components/ui/button";
import {
  CHECKLIST_CATEGORY_ORDER,
  checklistCategoryLabel,
} from "@/lib/onboardingCatalogApi";
import {
  domainProgress,
  filterChecklistItems,
  groupByCategory,
  type ChecklistFilterMode,
} from "@/lib/preCutoverChecklist";
import type { PreCutoverChecklistItem } from "@/lib/types";

export function PreCutoverChecklistList({
  items,
  signed,
  filter,
  onFilterChange,
  onToggle,
  loading,
  error,
}: {
  items: PreCutoverChecklistItem[];
  signed: Record<string, boolean>;
  filter: ChecklistFilterMode;
  onFilterChange: (mode: ChecklistFilterMode) => void;
  onToggle: (id: string, checked: boolean) => void;
  loading: boolean;
  error: string | null;
}) {
  const filtered = filterChecklistItems(items, signed, filter);
  const grouped = groupByCategory(filtered, CHECKLIST_CATEGORY_ORDER);

  return (
  <>
      <div className="flex flex-wrap items-center gap-2">
        <span className="text-compact text-muted-foreground">Show</span>
        <Button
          type="button"
          variant={filter === "all" ? "secondary" : "ghost"}
          size="sm"
          className="h-7 text-compact"
          onClick={() => onFilterChange("all")}
        >
          All
        </Button>
        <Button
          type="button"
          variant={filter === "remaining" ? "secondary" : "ghost"}
          size="sm"
          className="h-7 text-compact"
          onClick={() => onFilterChange("remaining")}
        >
          Remaining
        </Button>
      </div>
      {loading ? <p className="text-sm text-muted-foreground">Loading checklist…</p> : null}
      {error ? <p className="text-sm text-rose-400">{error}</p> : null}
      {!loading && !error ? (
        <div className="flex flex-col gap-4">
          {CHECKLIST_CATEGORY_ORDER.map((category) => {
            const allInCategory = grouped.get(category) ?? [];
            const fullCategory = groupByCategory(items, CHECKLIST_CATEGORY_ORDER).get(category) ?? [];
            const { checked, total } = domainProgress(fullCategory, signed);
            const rows = allInCategory;
            if (rows.length === 0 && filter === "remaining") return null;
            if (fullCategory.length === 0) return null;
            return (
              <section key={category} className="flex flex-col gap-2">
                <p className="text-compact font-medium uppercase tracking-wide text-muted-foreground">
                  {checklistCategoryLabel(category)}
                  <span className="ml-2 font-mono text-muted-foreground tabular-nums">
                    {checked}/{total}
                  </span>
                </p>
                {rows.length === 0 ? (
                  <p className="text-sm text-muted-foreground">All items in this domain verified.</p>
                ) : (
                  <ul className="flex flex-col gap-3">
                    {rows.map((item) => (
                      <PreCutoverChecklistItemRow
                        key={item.id}
                        item={item}
                        checked={Boolean(signed[item.id])}
                        onToggle={(value) => onToggle(item.id, value)}
                      />
                    ))}
                  </ul>
                )}
              </section>
            );
          })}
        </div>
      ) : null}
  </>
  );
}