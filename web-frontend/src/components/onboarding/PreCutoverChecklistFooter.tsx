"use client";

import { useEffect, useRef, useState } from "react";
import { Button } from "@/components/ui/button";
import { buildSignOffMarkdown, resetChecklistSignOff } from "@/lib/preCutoverChecklist";
import type { PreCutoverChecklistItem } from "@/lib/types";

export function PreCutoverChecklistFooter({
  siteId,
  items,
  signed,
  actorId,
  onReset,
}: {
  siteId: string;
  items: PreCutoverChecklistItem[];
  signed: Record<string, boolean>;
  actorId?: string;
  onReset: () => void;
}) {
  const [confirmReset, setConfirmReset] = useState(false);
  const [exportLive, setExportLive] = useState("");
  const confirmRef = useRef<HTMLDivElement>(null);

  useEffect(() => {
    if (!confirmReset) return;
    const onKey = (e: KeyboardEvent) => {
      if (e.key === "Escape") setConfirmReset(false);
    };
    window.addEventListener("keydown", onKey);
    return () => window.removeEventListener("keydown", onKey);
  }, [confirmReset]);

  const onExport = async () => {
    const md = buildSignOffMarkdown(items, signed, siteId, actorId);
    try {
      await navigator.clipboard.writeText(md);
      setExportLive("Sign-off copied");
      window.setTimeout(() => setExportLive(""), 2000);
    } catch {
      setExportLive("");
    }
  };

  const siteLabel = siteId.trim() || "(no site selected)";

  return (
    <div className="shrink-0 border-t border-border bg-card pt-3">
      <p className="text-xs text-muted-foreground">
        Saved locally in this browser for <span className="font-mono text-foreground">{siteLabel}</span>
      </p>
      <div className="mt-2 flex flex-wrap items-center gap-2">
        <Button type="button" variant="secondary" size="sm" onClick={() => void onExport()}>
          Copy sign-off summary (Markdown)
        </Button>
        {!confirmReset ? (
          <Button type="button" variant="ghost" size="sm" onClick={() => setConfirmReset(true)}>
            Reset
          </Button>
        ) : (
          <div
            ref={confirmRef}
            className="flex flex-wrap items-center gap-2"
            onBlur={(e) => {
              if (!confirmRef.current?.contains(e.relatedTarget as Node)) {
                setConfirmReset(false);
              }
            }}
          >
            <span className="text-compact text-muted-foreground">Clear local sign-off?</span>
            <Button
              type="button"
              variant="secondary"
              size="sm"
              onClick={() => {
                resetChecklistSignOff(siteId);
                onReset();
                setConfirmReset(false);
              }}
            >
              Confirm
            </Button>
            <Button type="button" variant="ghost" size="sm" onClick={() => setConfirmReset(false)}>
              Cancel
            </Button>
          </div>
        )}
      </div>
      <span className="sr-only" aria-live="polite">
        {exportLive}
      </span>
    </div>
  );
}