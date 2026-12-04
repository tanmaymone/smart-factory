"use client";

import { useEffect, useMemo, useState } from "react";
import { useAuth } from "@/components/AuthProvider";
import { PreCutoverChecklistList } from "@/components/onboarding/PreCutoverChecklistList";
import { Button } from "@/components/ui/button";
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogHeader,
  DialogTitle,
} from "@/components/ui/dialog";
import { fetchPreCutoverChecklist } from "@/lib/onboardingCatalogApi";
import {
  allItemsRequired,
  checklistProgress,
  CHECKLIST_STEP_FILTER_KEY,
  detectDefaultShell,
  loadChecklistShellPreference,
  loadChecklistSignOff,
  saveChecklistShellPreference,
  saveChecklistSignOff,
  type ChecklistFilterMode,
  type ChecklistShell,
} from "@/lib/preCutoverChecklist";
import type { PreCutoverChecklistItem } from "@/lib/types";

export function PreCutoverChecklistCard({
  siteId,
  lineId,
  wizardStep,
}: {
  siteId: string;
  lineId: string;
  wizardStep: 1 | 2 | 3 | 4;
}) {
  const { state: authState } = useAuth();
  const [drawerOpen, setDrawerOpen] = useState(false);
  const [inlineOpen, setInlineOpen] = useState(wizardStep === 4);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [items, setItems] = useState<PreCutoverChecklistItem[]>([]);
  const [signed, setSigned] = useState<Record<string, boolean>>({});
  const [filter, setFilter] = useState<ChecklistFilterMode>("all");
  const [shell, setShell] = useState<ChecklistShell>("bash");
  const [stepFilterOn, setStepFilterOn] = useState(false);

  useEffect(() => {
    if (wizardStep === 4) {
      setInlineOpen(true);
    } else {
      setInlineOpen(false);
      setDrawerOpen(false);
    }
  }, [wizardStep]);

  useEffect(() => {
    setSigned(loadChecklistSignOff(siteId, lineId));
  }, [siteId, lineId]);

  useEffect(() => {
    const stored = loadChecklistShellPreference();
    setShell(stored ?? detectDefaultShell());
    try {
      const stepPref = sessionStorage.getItem(CHECKLIST_STEP_FILTER_KEY);
      if (stepPref === "1") setStepFilterOn(true);
    } catch {
      // ignore
    }
  }, []);

  useEffect(() => {
    let cancelled = false;
    setLoading(true);
    void fetchPreCutoverChecklist()
      .then((body) => {
        if (cancelled) return;
        setItems(body.items);
        setError(null);
      })
      .catch(() => {
        if (cancelled) return;
        setError("Could not load the pre-cutover checklist.");
      })
      .finally(() => {
        if (!cancelled) setLoading(false);
      });
    return () => {
      cancelled = true;
    };
  }, []);

  const progress = useMemo(() => checklistProgress(items, signed), [items, signed]);
  const actorId =
    authState.status === "authenticated" ? authState.user.actorId : undefined;

  const toggleSignOff = (id: string, checked: boolean) => {
    setSigned((current) => {
      const next = { ...current, [id]: checked };
      saveChecklistSignOff(siteId, next);
      return next;
    });
  };

  const onShellChange = (next: ChecklistShell) => {
    setShell(next);
    saveChecklistShellPreference(next);
  };

  const onStepFilterChange = (on: boolean) => {
    setStepFilterOn(on);
    try {
      sessionStorage.setItem(CHECKLIST_STEP_FILTER_KEY, on ? "1" : "0");
    } catch {
      // ignore
    }
  };

  const progressLabel = `Pre-cutover checklist · ${progress.checked} / ${progress.total} verified`;
  const requiredLine =
    allItemsRequired(items) && items.length > 0
      ? `${items.length} required checks`
      : "Five domains to verify before production cutover.";

  const listProps = {
    items,
    signed,
    filter,
    onFilterChange: setFilter,
    onToggle: toggleSignOff,
    loading,
    error,
    siteId,
    shell,
    onShellChange,
    wizardStep,
    stepFilterOn,
    onStepFilterChange,
    actorId,
    onResetSignOff: () => setSigned({}),
  };

  const showInline = wizardStep === 4 && inlineOpen;
  const showSlimOnly = !showInline && !drawerOpen;

  return (
    <>
      <section className="rounded-lg border border-border bg-card/60 p-4">
        <div className="flex flex-wrap items-center justify-between gap-3">
          <div>
            <h2 className="text-sm font-semibold text-foreground">{progressLabel}</h2>
            <p className="text-sm text-muted-foreground">
              {wizardStep === 4
                ? "Complete required checks before activation."
                : "Reference anytime — wizard stays in view."}
            </p>
          </div>
          {wizardStep < 4 ? (
            <Button type="button" variant="secondary" size="sm" onClick={() => setDrawerOpen(true)}>
              Expand
            </Button>
          ) : inlineOpen ? (
            <Button type="button" variant="secondary" size="sm" onClick={() => setInlineOpen(false)}>
              Collapse
            </Button>
          ) : (
            <Button type="button" variant="secondary" size="sm" onClick={() => setInlineOpen(true)}>
              Expand
            </Button>
          )}
        </div>
        {showInline ? (
          <div className="mt-4 flex min-h-[24rem] flex-col">
            <PreCutoverChecklistList {...listProps} variant="inline" showFooter />
          </div>
        ) : null}
        {showSlimOnly && wizardStep < 4 ? (
          <p className="mt-2 text-xs text-muted-foreground">Collapsed — use Expand for the full checklist.</p>
        ) : null}
      </section>

      <Dialog open={drawerOpen} onOpenChange={setDrawerOpen}>
        <DialogContent className="left-auto right-0 top-0 flex h-full max-h-full w-[min(100%,40rem)] max-w-none translate-x-0 translate-y-0 flex-col overflow-hidden rounded-none rounded-l-lg border-border sm:max-w-[40rem]">
          <DialogHeader className="shrink-0">
            <DialogTitle>{progressLabel}</DialogTitle>
            <DialogDescription>{requiredLine}</DialogDescription>
          </DialogHeader>
          <PreCutoverChecklistList {...listProps} variant="drawer" showFooter />
        </DialogContent>
      </Dialog>
    </>
  );
}