"use client";

import { useState } from "react";
import { CommandButtonWithInfo } from "@/components/help/CommandButtonWithInfo";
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
import { createRecipe, type RecipeApiError } from "@/lib/recipeApi";

export function CreateRecipeDraftDialog({
  open,
  onOpenChange,
  siteId,
  lineId,
  onCreated,
}: {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  siteId: string;
  lineId: string;
  onCreated: (recipeId: string, versionId: string) => void | Promise<void>;
}) {
  const [code, setCode] = useState("");
  const [name, setName] = useState("");
  const [description, setDescription] = useState("");
  const [stepError, setStepError] = useState<RecipeApiError | null>(null);
  const [busy, setBusy] = useState(false);

  const reset = () => {
    setCode("");
    setName("");
    setDescription("");
    setStepError(null);
  };

  const onSubmit = async () => {
    setBusy(true);
    setStepError(null);
    try {
      const recipe = await createRecipe({
        siteId,
        lineId,
        code: code.trim(),
        name: name.trim(),
        description: description.trim() || null,
      });
      const draft = recipe.versions.find((v) => v.status === "DRAFT") ?? recipe.versions[0];
      if (!draft) {
        throw new Error("Recipe created without draft version");
      }
      reset();
      onOpenChange(false);
      await onCreated(recipe.id, draft.id);
    } catch (e) {
      setStepError(e as RecipeApiError);
    } finally {
      setBusy(false);
    }
  };

  return (
    <Dialog
      open={open}
      onOpenChange={(next) => {
        if (!next) reset();
        onOpenChange(next);
      }}
    >
      <DialogContent className="max-w-md">
        <DialogHeader>
          <DialogTitle className="font-display tracking-wide">New recipe</DialogTitle>
        </DialogHeader>
        <div className="flex flex-col gap-3">
          <div className="space-y-1">
            <Label htmlFor="recipe-code">Code</Label>
            <Input
              id="recipe-code"
              value={code}
              onChange={(e) => setCode(e.target.value)}
              placeholder="TEMP-HIGH-CUT-FEED"
              autoComplete="off"
            />
          </div>
          <div className="space-y-1">
            <Label htmlFor="recipe-name">Name</Label>
            <Input
              id="recipe-name"
              value={name}
              onChange={(e) => setName(e.target.value)}
              placeholder="High temp cut feed"
            />
          </div>
          <div className="space-y-1">
            <Label htmlFor="recipe-desc">Description</Label>
            <Input
              id="recipe-desc"
              value={description}
              onChange={(e) => setDescription(e.target.value)}
              placeholder="Optional"
            />
          </div>
          {stepError ? (
            <p className="text-sm text-rose-400" role="alert">
              {stepError.message}
            </p>
          ) : null}
        </div>
        <DialogFooter>
          <Button type="button" variant="secondary" onClick={() => onOpenChange(false)} disabled={busy}>
            Cancel
          </Button>
          <CommandButtonWithInfo termId="recipes.create-draft">
            <Button
              type="button"
              onClick={() => void onSubmit()}
              disabled={busy || !code.trim() || !name.trim()}
            >
              Create draft
            </Button>
          </CommandButtonWithInfo>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  );
}