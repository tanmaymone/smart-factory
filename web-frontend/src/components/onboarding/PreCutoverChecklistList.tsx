"use client";

import { useCallback, useMemo, useState } from "react";
import { PreCutoverChecklistFooter } from "@/components/onboarding/PreCutoverChecklistFooter";
import { PreCutoverChecklistItemRow } from "@/components/onboarding/PreCutoverChecklistItemRow";
import { PreCutoverChecklistToolbar } from "@/components/onboarding/PreCutoverChecklistToolbar";
import {
  CHECKLIST_CATEGORY_ORDER,
  checklistCategoryLabel,
} from "@/lib/onboardingCatalogApi";
import {
  allItemsRequired,
  applyStepRelevantFilter,
  filterChecklistItems,
  groupByCategory,
  type ChecklistFilterMode,
  type ChecklistShell,
} from "@/lib/preCutoverChecklist";
import type { ChecklistCategory, PreCutoverChecklistItem } from "@/lib/types";

const SCROLL_MT = "scroll-mt-36";

export function PreCutoverChecklistList({
  variant,
  items,
  signed,
  filter,
  onFilterChange,
  onToggle,
  loading,
  error,
  siteId,
  shell,
  onShellChange,
  wizardStep,
  stepFilterOn,
  onStepFilterChange,
  actorId,
  onResetSignOff,
  showFooter,
}: {
  variant: "drawer" | "inline";
  items: PreCutoverChecklistItem[];
  signed: Record<string, boolean>;
  filter: ChecklistFilterMode;
  onFilterChange: (mode: ChecklistFilterMode) => void;
  onToggle: (id: string, checked: boolean) => void;
  loading: boolean;
  error: string | null;
  siteId: string;
  shell: ChecklistShell;
  onShellChange: (shell: ChecklistShell) => void;
  wizardStep: 1 | 2 | 3 | 4;
  stepFilterOn: boolean;
  onStepFilterChange: (on: boolean) => void;
  actorId?: string;
  onResetSignOff: () => void;
  showFooter: boolean;
}) {
  const [expandedIds, setExpandedIds] = useState<Set<string>>(() => new Set());
  const hideRequiredBadge = allItemsRequired(items);

  const afterStatusFilter = useMemo(
    () => filterChecklistItems(items, signed, filter),
    [items, signed, filter],
  );
  const visibleItems = useMemo(
    () => applyStepRelevantFilter(afterStatusFilter, wizardStep, stepFilterOn),
    [afterStatusFilter, wizardStep, stepFilterOn],
  );
  const grouped = groupByCategory(visibleItems, CHECKLIST_CATEGORY_ORDER);
  const fullGrouped = groupByCategory(items, CHECKLIST_CATEGORY_ORDER);

  const categoryVisible = useCallback(
    (category: ChecklistCategory) => {
      const inStep = applyStepRelevantFilter(
        filterChecklistItems(items, signed, filter),
        wizardStep,
        stepFilterOn,
      );
      return inStep.some((i) => i.category === category);
    },
    [items, signed, filter, wizardStep, stepFilterOn],
  );

  const onJumpCategory = (category: ChecklistCategory) => {
    document.getElementById(`checklist-cat-${category}`)?.scrollIntoView({ block: "start" });
  };

  const onExpandAll = () => {
    setExpandedIds(new Set(items.map((i) => i.id)));
  };

  const onCollapseAll = () => {
    setExpandedIds(new Set());
  };

  return (
    <div className="flex min-h-0 flex-1 flex-col">
      <PreCutoverChecklistToolbar
        variant={variant}
        items={items}
        signed={signed}
        visibleItems={visibleItems}
        filter={filter}
        onFilterChange={onFilterChange}
        stepFilterOn={stepFilterOn}
        onStepFilterChange={onStepFilterChange}
        wizardStep={wizardStep}
        shell={shell}
        onShellChange={onShellChange}
        onExpandAll={onExpandAll}
        onCollapseAll={onCollapseAll}
        onJumpCategory={onJumpCategory}
        categoryVisible={categoryVisible}
      />
      <div className="scada-scrollbar min-h-0 flex-1 overflow-y-auto pr-1">
        {loading ? <p className="text-sm text-muted-foreground">Loading checklist…</p> : null}
        {error ? <p className="text-sm text-rose-400">{error}</p> : null}
        {!loading && !error ? (
          <div className="flex flex-col gap-4 pb-4 pt-2">
            {CHECKLIST_CATEGORY_ORDER.map((category) => {
              const fullCategory = fullGrouped.get(category) ?? [];
              const rows = grouped.get(category) ?? [];
              if (fullCategory.length === 0) return null;
              if (rows.length === 0) return null;
              return (
                <section
                  key={category}
                  id={`checklist-cat-${category}`}
                  className={`flex flex-col gap-2 ${SCROLL_MT}`}
                >
                  <p className="text-compact font-medium uppercase tracking-wide text-muted-foreground">
                    {checklistCategoryLabel(category)}
                  </p>
                  <ul className="flex flex-col gap-3">
                    {rows.map((item) => (
                      <PreCutoverChecklistItemRow
                        key={item.id}
                        item={item}
                        checked={Boolean(signed[item.id])}
                        onToggle={(value) => onToggle(item.id, value)}
                        hideRequiredBadge={hideRequiredBadge}
                        siteId={siteId}
                        shell={shell}
                        expanded={expandedIds.has(item.id)}
                        onExpandedChange={(open) => {
                          setExpandedIds((prev) => {
                            const next = new Set(prev);
                            if (open) next.add(item.id);
                            else next.delete(item.id);
                            return next;
                          });
                        }}
                      />
                    ))}
                  </ul>
                </section>
              );
            })}
          </div>
        ) : null}
      </div>
      {showFooter ? (
        <PreCutoverChecklistFooter
          siteId={siteId}
          items={items}
          signed={signed}
          actorId={actorId}
          onReset={onResetSignOff}
        />
      ) : null}
    </div>
  );
}