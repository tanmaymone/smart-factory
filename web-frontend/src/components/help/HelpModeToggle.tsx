"use client";

import { CircleHelp } from "lucide-react";
import { Button } from "@/components/ui/button";
import { useHelpModeOptional } from "@/components/help/HelpModeProvider";
import { cn } from "@/lib/utils";

export function HelpModeToggle({ className }: { className?: string }) {
  const helpMode = useHelpModeOptional();
  if (!helpMode) {
    return null;
  }
  const { definitionsVisible, toggleDefinitionsVisible } = helpMode;

  return (
    <Button
      type="button"
      size="sm"
      variant={definitionsVisible ? "secondary" : "ghost"}
      className={cn(
        "h-8 gap-1.5 px-2 text-sm font-medium",
        definitionsVisible &&
          "border border-cyan-500/35 bg-cyan-400/10 text-foreground shadow-[inset_0_1px_0_0_rgba(255,255,255,0.04)]",
        className,
      )}
      aria-pressed={definitionsVisible}
      aria-label={definitionsVisible ? "Hide field definitions" : "Show field definitions"}
      title={definitionsVisible ? "Hide definitions (?)" : "Show definitions (?)"}
      onClick={toggleDefinitionsVisible}
    >
      <CircleHelp className="size-4 shrink-0" aria-hidden />
      <span className="hidden sm:inline">Definitions</span>
    </Button>
  );
}