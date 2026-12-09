"use client";

import { useMemo, useState } from "react";
import { Button } from "@/components/ui/button";
import {
  Dialog,
  DialogContent,
  DialogFooter,
  DialogHeader,
  DialogTitle,
} from "@/components/ui/dialog";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { createBatch, type RecipeApiError } from "@/lib/recipeApi";
import type { RecipeResponse, RecipeVersionSummaryResponse } from "@/lib/recipeTypes";

export function StartBatchDialog({
  open,
  siteId,
  lineId,
  recipes,
  onOpenChange,
  onCreated,
}: {
  open: boolean;
  siteId: string;
  lineId: string;
  recipes: RecipeResponse[];
  onOpenChange: (open: boolean) => void;
  onCreated: (batchId: string) => void;
}) {
  const approvedVersions = useMemo(() => {
    const rows: (RecipeVersionSummaryResponse & { recipeCode: string })[] = [];
    for (const recipe of recipes) {
      for (const version of recipe.versions) {
        if (version.status === "APPROVED") {
          rows.push({ ...version, recipeCode: recipe.code });
        }
      }
    }
    return rows;
  }, [recipes]);

  const [versionId, setVersionId] = useState(approvedVersions[0]?.id ?? "");
  const [batchCode, setBatchCode] = useState("");
  const [error, setError] = useState<RecipeApiError | null>(null);
  const [loading, setLoading] = useState(false);

  const submit = async () => {
    setLoading(true);
    setError(null);
    try {
      const created = await createBatch({
        siteId,
        lineId,
        recipeVersionId: versionId,
        batchCode,
        startImmediately: true,
        batchContext: null,
        notes: null,
      });
      onCreated(created.id);
      onOpenChange(false);
    } catch (e) {
      setError(e as RecipeApiError);
    } finally {
      setLoading(false);
    }
  };

  return (
    <Dialog open={open} onOpenChange={onOpenChange}>
      <DialogContent data-testid="start-batch-dialog">
        <DialogHeader>
          <DialogTitle>Start batch</DialogTitle>
        </DialogHeader>
        <div className="space-y-2">
          <Label htmlFor="recipe-version">Approved recipe version</Label>
          <select
            id="recipe-version"
            className="w-full rounded border border-border bg-background px-2 py-1 text-sm"
            value={versionId}
            onChange={(e) => setVersionId(e.target.value)}
          >
            {approvedVersions.map((v) => (
              <option key={v.id} value={v.id}>
                {v.recipeCode === "QUICK" ? "Quick Rules" : `${v.recipeCode} v${v.versionNumber}`}
              </option>
            ))}
          </select>
          <Label htmlFor="batch-code">Batch code</Label>
          <Input id="batch-code" value={batchCode} onChange={(e) => setBatchCode(e.target.value)} />
        </div>
        {error ? (
          <p className="text-sm text-rose-400">
            {error.code}: {error.message}
          </p>
        ) : null}
        <DialogFooter>
          <Button type="button" disabled={loading || !batchCode || !versionId} onClick={() => void submit()}>
            Create &amp; start
          </Button>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  );
}