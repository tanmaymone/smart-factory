"use client";

import { Button } from "@/components/ui/button";
import { CHECKLIST_CATEGORY_ORDER } from "@/lib/onboardingCatalogApi";
import {
  CATEGORY_SHORT_LABEL,
  checklistProgress,
  domainProgress,
  type ChecklistFilterMode,
  type ChecklistShell,
} from "@/lib/preCutoverChecklist";
import type { ChecklistCategory, PreCutoverChecklistItem } from "@/lib/types";
import { cn } from "@/lib/utils";

export function PreCutoverChecklistToolbar({
  variant,
  items,
  signed,
  visibleItems,
  filter,
  onFilterChange,
  stepFilterOn,
  onStepFilterChange,
  wizardStep,
  shell,
  onShellChange,
  onExpandAll,
  onCollapseAll,
  onJumpCategory,
  categoryVisible,
}: {
  variant: "drawer" | "inline";
  items: PreCutoverChecklistItem[];
  signed: Record<string, boolean>;
  visibleItems: PreCutoverChecklistItem[];
  filter: ChecklistFilterMode;
  onFilterChange: (mode: ChecklistFilterMode) => void;
  stepFilterOn: boolean;
  onStepFilterChange: (on: boolean) => void;
  wizardStep: 1 | 2 | 3 | 4;
  shell: ChecklistShell;
  onShellChange: (shell: ChecklistShell) => void;
  onExpandAll: () => void;
  onCollapseAll: () => void;
  onJumpCategory: (category: ChecklistCategory) => void;
  categoryVisible: (category: ChecklistCategory) => boolean;
}) {
  const progress = checklistProgress(items, signed);
  const pct = progress.total > 0 ? Math.round((progress.checked / progress.total) * 100) : 0;

  return (
    <div
      className={cn(
        "z-10 shrink-0 border-b border-border bg-card pb-3",
        variant === "inline" && "sticky top-14",
      )}
    >
      <div className="mb-2 h-1 w-full overflow-hidden rounded-sm bg-muted">
        <div className="h-full bg-emerald-500/70 transition-all" style={{ width: `${pct}%` }} />
      </div>
      <div className="flex flex-wrap items-center gap-2">
        <span className="text-compact text-muted-foreground">Show</span>
        {(["all", "remaining", "verified"] as const).map((mode) => (
          <Button
            key={mode}
            type="button"
            variant={filter === mode ? "secondary" : "ghost"}
            size="sm"
            className="h-7 text-compact capitalize"
            onClick={() => onFilterChange(mode)}
          >
            {mode}
          </Button>
        ))}
        <span className="text-muted-foreground">|</span>
        <Button type="button" variant="ghost" size="sm" className="h-7 text-compact" onClick={onExpandAll}>
          Expand all
        </Button>
        <Button type="button" variant="ghost" size="sm" className="h-7 text-compact" onClick={onCollapseAll}>
          Collapse all
        </Button>
      </div>
      <div className="mt-2 flex flex-wrap items-center gap-2">
        {CHECKLIST_CATEGORY_ORDER.map((category) => {
          const full = items.filter((i) => i.category === category);
          const { checked, total } = domainProgress(full, signed);
          const visible = categoryVisible(category);
          return (
            <Button
              key={category}
              type="button"
              variant="ghost"
              size="sm"
              disabled={!visible}
              className={cn(
                "h-7 font-mono text-compact tabular-nums",
                !visible && "opacity-40",
              )}
              onClick={() => {
                if (!visible) {
                  onFilterChange("all");
                  onStepFilterChange(false);
                  return;
                }
                onJumpCategory(category);
              }}
            >
              {CATEGORY_SHORT_LABEL[category]} {checked}/{total}
            </Button>
          );
        })}
      </div>
      <div className="mt-2 flex flex-wrap items-center gap-2">
        <span className="text-compact text-muted-foreground">Shell</span>
        {(["bash", "powershell"] as const).map((s) => (
          <Button
            key={s}
            type="button"
            variant={shell === s ? "secondary" : "ghost"}
            size="sm"
            className="h-7 text-compact capitalize"
            onClick={() => onShellChange(s)}
          >
            {s === "powershell" ? "PowerShell" : "Bash"}
          </Button>
        ))}
        {wizardStep < 4 ? (
          <>
            <span className="text-muted-foreground">|</span>
            <Button
              type="button"
              variant={stepFilterOn ? "secondary" : "ghost"}
              size="sm"
              className="h-7 text-compact"
              onClick={() => onStepFilterChange(!stepFilterOn)}
            >
              Relevant to Step {wizardStep}
            </Button>
            {stepFilterOn ? (
              <span className="text-xs text-muted-foreground">
                Showing {visibleItems.length} of {items.length}
              </span>
            ) : null}
          </>
        ) : null}
      </div>
    </div>
  );
}