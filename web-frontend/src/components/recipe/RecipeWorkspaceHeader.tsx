"use client";

import { useState } from "react";
import { CommandButtonWithInfo } from "@/components/help/CommandButtonWithInfo";
import { RecipeOverflowMenu } from "@/components/recipe/RecipeOverflowMenu";
import { Button } from "@/components/ui/button";
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogFooter,
  DialogHeader,
  DialogTitle,
} from "@/components/ui/dialog";
import { StatusLedBadge } from "@/components/ui/status-led-badge";
import type { RecipeVersionStatus, RecipeVersionSummaryResponse } from "@/lib/recipeTypes";
import { cn } from "@/lib/utils";

function statusTone(status: RecipeVersionStatus): "good" | "idle" | "warn" {
  if (status === "APPROVED") return "good";
  if (status === "ARCHIVED") return "idle";
  return "warn";
}

export function RecipeWorkspaceHeader({
  recipeCode,
  versionNumber,
  status,
  live,
  notLiveReason,
  versions,
  selectedVersionId,
  onSelectVersion,
  canWrite,
  canApprove,
  selfApproval,
  busy,
  jsonOpen,
  onJsonToggle,
  onSaveDraft,
  onApprove,
  onGoLive,
  onDisarm,
  onArchive,
  showDraftActions,
  showLiveActions,
}: {
  recipeCode: string;
  versionNumber: number;
  status: RecipeVersionStatus;
  live: boolean;
  notLiveReason: string | null;
  versions: RecipeVersionSummaryResponse[];
  selectedVersionId: string;
  onSelectVersion: (versionId: string) => void;
  canWrite: boolean;
  canApprove: boolean;
  selfApproval: boolean;
  busy: boolean;
  jsonOpen: boolean;
  onJsonToggle: () => void;
  onSaveDraft?: () => void;
  onApprove?: () => void;
  onGoLive?: () => void;
  onDisarm?: () => void;
  onArchive?: () => void;
  showDraftActions: boolean;
  showLiveActions: boolean;
}) {
  const [disarmOpen, setDisarmOpen] = useState(false);

  return (
    <>
      <header
        data-testid="recipe-workspace-header"
        className="sticky top-0 z-10 -mx-1 space-y-3 border-b border-border bg-background/95 px-1 pb-3 backdrop-blur-sm"
      >
        <div className="flex flex-wrap items-center gap-2">
          <h2 className="text-lg font-display tracking-wide">{recipeCode}</h2>
          <StatusLedBadge tone={statusTone(status)}>v{versionNumber}</StatusLedBadge>
          <StatusLedBadge tone={statusTone(status)}>{status}</StatusLedBadge>
          {live ? (
            <StatusLedBadge tone="good" data-testid="recipe-live-badge">
              Live
            </StatusLedBadge>
          ) : notLiveReason ? (
            <span className="text-compact text-amber-400">{notLiveReason}</span>
          ) : null}
          <div className="ml-auto flex flex-wrap items-center gap-2">
            <CommandButtonWithInfo
              termId="recipes.json-preview"
              cue="muted"
              triggerAriaLabel="Help for JSON preview"
            >
              <Button
                type="button"
                size="sm"
                variant="secondary"
                aria-pressed={jsonOpen}
                data-testid="recipe-json-toggle"
                onClick={onJsonToggle}
              >
                &lt;/&gt; JSON
              </Button>
            </CommandButtonWithInfo>
            {showLiveActions && canWrite && status === "APPROVED" ? (
              live ? (
                <CommandButtonWithInfo termId="recipes.disarm">
                  <Button
                    type="button"
                    size="sm"
                    variant="secondary"
                    disabled={busy}
                    data-testid="recipe-disarm"
                    className="border-amber-600/50 bg-amber-950/25 text-amber-100 hover:border-amber-500/60 hover:bg-amber-950/45"
                    onClick={() => setDisarmOpen(true)}
                  >
                    Disarm
                  </Button>
                </CommandButtonWithInfo>
              ) : (
                <CommandButtonWithInfo termId="recipes.live-toggle">
                  <Button
                    type="button"
                    size="sm"
                    disabled={busy}
                    data-testid="recipe-go-live"
                    onClick={() => onGoLive?.()}
                  >
                    Go Live
                  </Button>
                </CommandButtonWithInfo>
              )
            ) : null}
            {showDraftActions && canWrite ? (
              <CommandButtonWithInfo termId="recipes.save-draft">
                <Button
                  type="button"
                  size="sm"
                  disabled={busy}
                  onClick={() => onSaveDraft?.()}
                >
                  Save draft
                </Button>
              </CommandButtonWithInfo>
            ) : null}
            {showDraftActions && canApprove && !selfApproval ? (
              <CommandButtonWithInfo termId="recipes.approve-version">
                <Button
                  type="button"
                  size="sm"
                  variant="secondary"
                  disabled={busy}
                  onClick={() => onApprove?.()}
                >
                  Approve
                </Button>
              </CommandButtonWithInfo>
            ) : null}
            {onArchive ? (
              <RecipeOverflowMenu
                canArchive={showLiveActions && canWrite && status === "APPROVED"}
                busy={busy}
                onArchive={onArchive}
              />
            ) : null}
          </div>
        </div>
        {versions.length > 1 ? (
          <div className="flex flex-wrap gap-1" role="tablist" aria-label="Recipe versions">
            {versions.map((v) => (
              <Button
                key={v.id}
                type="button"
                size="sm"
                role="tab"
                aria-selected={selectedVersionId === v.id}
                variant={selectedVersionId === v.id ? "secondary" : "ghost"}
                className={cn(
                  "h-7 text-compact",
                  selectedVersionId === v.id && "border border-border-emphasis bg-muted/50",
                )}
                onClick={() => onSelectVersion(v.id)}
              >
                v{v.versionNumber}
                {v.status === "ARCHIVED" || v.status === "DRAFT" ? ` · ${v.status}` : ""}
              </Button>
            ))}
          </div>
        ) : null}
      </header>
      <Dialog open={disarmOpen} onOpenChange={setDisarmOpen}>
        <DialogContent className="max-w-md">
          <DialogHeader>
            <DialogTitle className="font-display tracking-wide">Take recipe offline?</DialogTitle>
            <DialogDescription>
              Disarming stops automatic writes from this recipe. The plant will no longer receive
              auto-commands from this rule until you go Live again.
            </DialogDescription>
          </DialogHeader>
          <DialogFooter className="gap-2">
            <Button type="button" variant="secondary" onClick={() => setDisarmOpen(false)}>
              Cancel
            </Button>
            <Button
              type="button"
              variant="danger"
              disabled={busy}
              onClick={() => {
                setDisarmOpen(false);
                onDisarm?.();
              }}
            >
              Disarm
            </Button>
          </DialogFooter>
        </DialogContent>
      </Dialog>
    </>
  );
}