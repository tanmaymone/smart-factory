"use client";

import { useState } from "react";
import { MoreHorizontal } from "lucide-react";
import { Button } from "@/components/ui/button";
import { Popover, PopoverContent, PopoverTrigger } from "@/components/ui/popover";
import { CommandButtonWithInfo } from "@/components/help/CommandButtonWithInfo";

export function RecipeOverflowMenu({
  canArchive,
  busy,
  onArchive,
}: {
  canArchive: boolean;
  busy: boolean;
  onArchive: () => void;
}) {
  const [open, setOpen] = useState(false);
  if (!canArchive) return null;

  return (
    <Popover open={open} onOpenChange={setOpen}>
      <PopoverTrigger asChild>
        <Button
          type="button"
          size="sm"
          variant="secondary"
          aria-label="Recipe lifecycle actions"
          data-testid="recipe-overflow-trigger"
        >
          <MoreHorizontal className="h-4 w-4" aria-hidden />
        </Button>
      </PopoverTrigger>
      <PopoverContent align="end" className="w-48 p-2">
        <CommandButtonWithInfo termId="recipes.archive-version">
          <Button
            type="button"
            size="sm"
            variant="secondary"
            className="w-full justify-start"
            disabled={busy}
            data-testid="recipe-overflow-archive"
            onClick={() => {
              setOpen(false);
              onArchive();
            }}
          >
            Archive version
          </Button>
        </CommandButtonWithInfo>
      </PopoverContent>
    </Popover>
  );
}