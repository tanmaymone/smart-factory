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
import { isRegistryLive } from "@/lib/registryLiveness";
import {
  createRecipe,
  createRecipePhase,
  createRecipeVersion,
  type RecipeApiError,
} from "@/lib/recipeApi";
import type { CqaDto, RecipeVersionCreateRequest, TargetSetpointDto } from "@/lib/recipeTypes";
import type { TagMapping } from "@/lib/types";

type WizardStep = "recipe" | "version" | "phase";

const emptyCqa = (): CqaDto => ({
  metric: "",
  unit: null,
  targetMin: null,
  targetMax: null,
  notes: null,
});

export function CreateRecipeDraftDialog({
  open,
  onOpenChange,
  siteId,
  lineId,
  tags,
  onCreated,
  onPartialSuccess,
}: {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  siteId: string;
  lineId: string;
  tags: TagMapping[];
  onCreated: (versionId: string) => void | Promise<void>;
  onPartialSuccess: () => void;
}) {
  const [code, setCode] = useState("");
  const [name, setName] = useState("");
  const [description, setDescription] = useState("");
  const [productFamily, setProductFamily] = useState("");
  const [cqaRows, setCqaRows] = useState<CqaDto[]>([]);
  const [phaseCode, setPhaseCode] = useState("RUN");
  const [phaseName, setPhaseName] = useState("Run");
  const [setpoints, setSetpoints] = useState<TargetSetpointDto[]>([]);
  const [allowedMv, setAllowedMv] = useState<string[]>([]);
  const [recipeId, setRecipeId] = useState<string | null>(null);
  const [versionId, setVersionId] = useState<string | null>(null);
  const [failedStep, setFailedStep] = useState<WizardStep | null>(null);
  const [stepError, setStepError] = useState<RecipeApiError | null>(null);
  const [busy, setBusy] = useState(false);

  const writableTags = useMemo(
    () =>
      tags.filter((t) =>
        isRegistryLive({
          siteLifecycle: "ACTIVE",
          lineLifecycle: "ACTIVE",
          tagLifecycle: t.lifecycle,
        }),
      ).filter((t) => t.writable),
    [tags],
  );

  const numericTags = useMemo(
    () =>
      tags.filter(
        (t) =>
          isRegistryLive({
            siteLifecycle: "ACTIVE",
            lineLifecycle: "ACTIVE",
            tagLifecycle: t.lifecycle,
          }) && (t.dataType === "FLOAT" || t.dataType === "INT"),
      ),
    [tags],
  );

  const resetForm = () => {
    setRecipeId(null);
    setVersionId(null);
    setFailedStep(null);
    setStepError(null);
  };

  const handleOpenChange = (next: boolean) => {
    if (!next && busy) {
      return;
    }
    if (!next && (recipeId || versionId)) {
      onPartialSuccess();
    }
    if (!next) {
      resetForm();
    }
    onOpenChange(next);
  };

  const run = async () => {
    setBusy(true);
    setStepError(null);
    setFailedStep(null);
    let partial = false;
    try {
      let rid = recipeId;
      if (!rid) {
        setFailedStep("recipe");
        const recipe = await createRecipe({
          siteId,
          lineId,
          code: code.trim(),
          name: name.trim(),
          description: description.trim() || null,
        });
        rid = recipe.id;
        setRecipeId(rid);
        partial = true;
      }

      let vid = versionId;
      if (!vid) {
        setFailedStep("version");
        const cqa =
          cqaRows.length > 0
            ? cqaRows.filter((r) => r.metric.trim())
            : [];
        const versionBody: RecipeVersionCreateRequest = {
          productFamily: productFamily.trim() || null,
          cqa: cqa.length ? cqa : null,
          failureModes: null,
          cloneFromVersionId: null,
        };
        const version = await createRecipeVersion(rid, versionBody);
        vid = version.id;
        setVersionId(vid);
        partial = true;
      }

      setFailedStep("phase");
      await createRecipePhase(vid, {
        sequenceOrder: 1,
        phaseCode: phaseCode.trim(),
        name: phaseName.trim(),
        phaseObjective: null,
        entryCriteria: null,
        exitCriteria: null,
        targetDurationSec: null,
        maxDurationSec: null,
        targetSetpoints: setpoints.filter((sp) => sp.tagCode.trim()),
        allowedManipulatedTags: allowedMv,
      });
      await onCreated(vid);
      resetForm();
      handleOpenChange(false);
    } catch (e) {
      const err = e as RecipeApiError;
      setStepError(err);
      if (partial || recipeId || versionId) {
        onPartialSuccess();
      }
    } finally {
      setBusy(false);
    }
  };

  return (
    <Dialog open={open} onOpenChange={handleOpenChange}>
      <DialogContent className="max-h-[90vh] overflow-y-auto" data-testid="create-recipe-draft">
        <DialogHeader>
          <DialogTitle>Create recipe &amp; draft v1</DialogTitle>
        </DialogHeader>
        {stepError ? (
          <div className="text-sm text-rose-400" data-testid="create-recipe-error">
            <p>
              {failedStep}: {stepError.code} — {stepError.message}
            </p>
            {stepError.fieldErrors.length > 0 ? (
              <ul className="mt-1 list-disc pl-4">
                {stepError.fieldErrors.map((fe) => (
                  <li key={`${fe.field}:${fe.message}`}>
                    {fe.field}: {fe.message}
                  </li>
                ))}
              </ul>
            ) : null}
          </div>
        ) : null}
        <div className="grid gap-3 text-sm">
          {!recipeId ? (
            <>
              <div className="space-y-1">
                <Label htmlFor="create-recipe-code">Recipe code</Label>
                <Input id="create-recipe-code" value={code} onChange={(e) => setCode(e.target.value)} />
              </div>
              <div className="space-y-1">
                <Label htmlFor="create-recipe-name">Name</Label>
                <Input id="create-recipe-name" value={name} onChange={(e) => setName(e.target.value)} />
              </div>
              <div className="space-y-1">
                <Label htmlFor="create-recipe-desc">Description (optional)</Label>
                <Input id="create-recipe-desc" value={description} onChange={(e) => setDescription(e.target.value)} />
              </div>
            </>
          ) : (
            <p className="text-muted-foreground">Recipe saved — resume from version or phase.</p>
          )}
          {!versionId ? (
            <>
              <div className="space-y-1">
                <Label>Product family</Label>
                <Input value={productFamily} onChange={(e) => setProductFamily(e.target.value)} />
              </div>
              <Button
                type="button"
                size="sm"
                variant="secondary"
                onClick={() => setCqaRows((rows) => [...rows, emptyCqa()])}
              >
                Add CQA row
              </Button>
              {cqaRows.map((row, i) => (
                <Input
                  key={`cqa-${i}`}
                  placeholder="CQA metric"
                  value={row.metric}
                  onChange={(e) =>
                    setCqaRows((rows) =>
                      rows.map((r, j) => (j === i ? { ...r, metric: e.target.value } : r)),
                    )
                  }
                />
              ))}
            </>
          ) : null}
          <div className="space-y-1">
            <Label>Phase code</Label>
            <Input value={phaseCode} onChange={(e) => setPhaseCode(e.target.value)} />
          </div>
          <div className="space-y-1">
            <Label>Phase name</Label>
            <Input value={phaseName} onChange={(e) => setPhaseName(e.target.value)} />
          </div>
          <Button
            type="button"
            size="sm"
            variant="secondary"
            onClick={() =>
              setSetpoints((prev) => [
                ...prev,
                { tagCode: numericTags[0]?.tagCode ?? "", targetValue: 0, tolerance: null, unit: null },
              ])
            }
          >
            Add setpoint
          </Button>
          {setpoints.map((sp, i) => (
            <div key={`sp-${i}`} className="flex flex-wrap gap-2">
              <select
                className="rounded border border-border bg-background px-2 py-1"
                value={sp.tagCode}
                onChange={(e) =>
                  setSetpoints((rows) =>
                    rows.map((r, j) => (j === i ? { ...r, tagCode: e.target.value } : r)),
                  )
                }
              >
                {numericTags.map((t) => (
                  <option key={t.id} value={t.tagCode}>
                    {t.tagCode}
                  </option>
                ))}
              </select>
              <Input
                type="number"
                className="w-28"
                value={sp.targetValue}
                onChange={(e) =>
                  setSetpoints((rows) =>
                    rows.map((r, j) =>
                      j === i ? { ...r, targetValue: Number(e.target.value) } : r,
                    ),
                  )
                }
              />
            </div>
          ))}
          <Label>Allowed manipulated tags</Label>
          <p className="text-compact text-muted-foreground">
            {allowedMv.join(", ") || "—"}
          </p>
          {writableTags.map((t) => (
            <label key={t.id} className="flex items-center gap-2 text-compact">
              <input
                type="checkbox"
                checked={allowedMv.includes(t.tagCode)}
                onChange={(e) =>
                  setAllowedMv((prev) =>
                    e.target.checked
                      ? [...prev, t.tagCode]
                      : prev.filter((c) => c !== t.tagCode),
                  )
                }
              />
              {t.tagCode}
            </label>
          ))}
        </div>
        <DialogFooter>
          <Button
            type="button"
            disabled={busy || !code.trim() || !name.trim()}
            onClick={() => void run()}
          >
            {recipeId || versionId ? "Resume create" : "Create draft"}
          </Button>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  );
}