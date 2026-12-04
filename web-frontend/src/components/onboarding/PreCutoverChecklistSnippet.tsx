"use client";

import { useMemo, useState } from "react";
import { Check, Copy } from "lucide-react";
import { Button } from "@/components/ui/button";
import {
  formatSnippetForShell,
  interpolateChecklistSiteId,
  snippetContextLabel,
  type ChecklistShell,
} from "@/lib/preCutoverChecklist";
import { cn } from "@/lib/utils";

export function PreCutoverChecklistSnippet({
  rawCommand,
  siteId,
  shell,
}: {
  rawCommand: string;
  siteId: string;
  shell: ChecklistShell;
}) {
  const [copied, setCopied] = useState(false);
  const [liveMessage, setLiveMessage] = useState("");

  const displayText = useMemo(() => {
    const withSite = interpolateChecklistSiteId(rawCommand, siteId);
    return formatSnippetForShell(withSite, shell);
  }, [rawCommand, siteId, shell]);

  const context = snippetContextLabel(displayText);
  const siteHighlight = siteId.trim() && rawCommand.includes("<siteId>");

  const onCopy = async () => {
    try {
      await navigator.clipboard.writeText(displayText);
      setCopied(true);
      setLiveMessage("Copied");
      window.setTimeout(() => {
        setCopied(false);
        setLiveMessage("");
      }, 2000);
    } catch {
      setCopied(false);
      setLiveMessage("");
    }
  };

  return (
    <div className="mt-2">
      <p className="mb-1 text-xs text-muted-foreground">{context}</p>
      <div className="relative rounded border border-border bg-background p-2">
        <pre
          className={cn(
            "mono min-w-0 whitespace-pre-wrap break-words pr-10 font-mono text-xs text-cyan-400 tabular-nums",
          )}
        >
          {siteHighlight ? (
            <>
              {displayText.split(siteId.trim()).map((part, i, arr) => (
                <span key={i}>
                  {part}
                  {i < arr.length - 1 ? (
                    <span className="rounded-sm bg-cyan-500/20 px-0.5 text-cyan-300">{siteId.trim()}</span>
                  ) : null}
                </span>
              ))}
            </>
          ) : (
            displayText
          )}
        </pre>
        <Button
          type="button"
          variant="ghost"
          size="sm"
          className="absolute right-1 top-1 h-7 w-7 px-0 text-muted-foreground hover:text-foreground"
          aria-label="Copy command"
          onClick={() => void onCopy()}
        >
          {copied ? (
            <Check className="h-3.5 w-3.5 text-emerald-400" aria-hidden />
          ) : (
            <Copy className="h-3.5 w-3.5" aria-hidden />
          )}
        </Button>
        <span className="sr-only" aria-live="polite">
          {liveMessage}
        </span>
      </div>
    </div>
  );
}