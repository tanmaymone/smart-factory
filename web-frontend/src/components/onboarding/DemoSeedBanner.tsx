"use client";

import { useState } from "react";
import { Button } from "@/components/ui/button";
import { RegistryScopeDeleteDialog, type ScopeDeleteTarget } from "@/components/registry/RegistryScopeDeleteDialog";
import { hasDemoSeedSites } from "@/lib/registryDeleteImpact";

export function DemoSeedBanner({
  siteIds,
  onCleared,
}: {
  siteIds: string[];
  onCleared: () => void | Promise<void>;
}) {
  const [open, setOpen] = useState(false);
  const [target, setTarget] = useState<ScopeDeleteTarget | null>(null);

  if (!hasDemoSeedSites(siteIds)) {
    return null;
  }

  return (
    <>
      <div className="flex flex-col gap-2 rounded-md border border-border bg-background/80 px-3 py-2 text-sm sm:flex-row sm:items-center sm:justify-between">
        <p className="text-muted-foreground">
          Demo sites <span className="font-mono text-secondary-foreground">(INDORE, PUNE)</span> are loaded for
          local testing.
        </p>
        <Button
          type="button"
          variant="secondary"
          size="sm"
          className="border-border text-foreground"
          onClick={() => {
            setTarget({ kind: "demo" });
            setOpen(true);
          }}
        >
          Remove demo data
        </Button>
      </div>
      <RegistryScopeDeleteDialog
        open={open}
        target={target}
        onOpenChange={setOpen}
        onDeleted={onCleared}
      />
    </>
  );
}