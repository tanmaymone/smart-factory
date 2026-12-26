"use client";

import { Button } from "@/components/ui/button";
import { HmiCollapsibleSection } from "@/components/hmi/HmiCollapsibleSection";
import { elementLayerLabel } from "@/lib/hmi/paletteDefaults";
import type { HmiElement } from "@/lib/hmiTypes";
import { cn } from "@/lib/utils";

export function HmiLayersPanel({
  elements,
  selectedIds,
  onSelect,
  compact,
}: {
  elements: HmiElement[];
  selectedIds: string[];
  onSelect: (ids: string[], anchorId: string) => void;
  /** Tighter max height when stacked above the inspector in design focus. */
  compact?: boolean;
}) {
  const sorted = [...elements].sort((a, b) => b.z - a.z || a.id.localeCompare(b.id));
  return (
    <HmiCollapsibleSection
      title="Layers"
      sectionId="hmi-layers"
      defaultExpanded={false}
      bodyClassName={cn(
        "gap-0.5 overflow-y-auto",
        compact ? "max-h-36" : "max-h-[50vh]",
      )}
    >
      {sorted.map((el) => (
        <Button
          key={el.id}
          type="button"
          variant="ghost"
          size="sm"
          className={cn(
            "h-auto justify-start px-2 py-1 font-mono text-compact",
            selectedIds.includes(el.id) && "bg-secondary",
          )}
          onClick={() => onSelect([el.id], el.id)}
        >
          <span className="truncate text-muted-foreground">{el.z}</span>
          <span className="mx-1 text-muted-foreground">·</span>
          <span className="truncate">{el.type}</span>
          <span className="mx-1 text-muted-foreground">·</span>
          <span className="truncate text-foreground">{elementLayerLabel(el)}</span>
        </Button>
      ))}
    </HmiCollapsibleSection>
  );
}