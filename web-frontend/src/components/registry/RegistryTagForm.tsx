"use client";

import { useEffect, useState } from "react";
import { RegistryTagFormFields } from "@/components/registry/RegistryTagFormFields";
import { CommandButtonWithInfo } from "@/components/help/CommandButtonWithInfo";
import { Button } from "@/components/ui/button";
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogFooter,
  DialogHeader,
  DialogTitle,
} from "@/components/ui/dialog";
import { validateTagBounds } from "@/lib/registryBounds";
import {
  emptyRegistryForm,
  normalizeRegistryRequest,
  tagMappingToRequest,
} from "@/lib/registryForm";
import { registryCreateScopeLine, type ResolvedEntityLabels } from "@/lib/entityLabels";
import type {
  RegistryErrorResponse,
  TagMapping,
  TagMappingRequest,
} from "@/lib/types";

export function RegistryTagForm({
  open,
  mode,
  siteId,
  lineId,
  entityLabels,
  initial,
  submitting,
  error,
  onOpenChange,
  onSubmit,
  testedEndpointUrl,
}: {
  open: boolean;
  mode: "create" | "edit";
  siteId: string;
  lineId: string;
  testedEndpointUrl?: string;
  entityLabels: ResolvedEntityLabels;
  initial: TagMapping | null;
  submitting: boolean;
  error: RegistryErrorResponse | null;
  onOpenChange: (open: boolean) => void;
  onSubmit: (body: TagMappingRequest) => void;
}) {
  const [form, setForm] = useState<TagMappingRequest>(() =>
    emptyRegistryForm(siteId, lineId, testedEndpointUrl),
  );
  const [clientIssues, setClientIssues] = useState<
    { field: string; message: string }[]
  >([]);

  useEffect(() => {
    if (!open) {
      return;
    }
    setClientIssues([]);
    setForm(
      initial ? tagMappingToRequest(initial) : emptyRegistryForm(siteId, lineId, testedEndpointUrl),
    );
  }, [open, initial, siteId, lineId, testedEndpointUrl]);

  const patch = <K extends keyof TagMappingRequest>(
    key: K,
    value: TagMappingRequest[K],
  ) => setForm((prev) => ({ ...prev, [key]: value }));

  const handleSubmit = () => {
    const body = normalizeRegistryRequest(
      form,
      mode === "edit" ? { siteId, lineId } : undefined,
    );
    const issues = validateTagBounds(body);
    setClientIssues(issues);
    if (issues.length > 0) {
      return;
    }
    onSubmit(body);
  };

  return (
    <Dialog open={open} onOpenChange={onOpenChange}>
      <DialogContent className="w-[min(100%-2rem,40rem)]">
        <DialogHeader>
          <DialogTitle>{mode === "create" ? "Create tag" : "Edit tag"}</DialogTitle>
          <DialogDescription>
            {mode === "edit"
              ? "siteId and lineId are immutable on update."
              : "Register a new tag mapping for the scope selected in the header above."}
          </DialogDescription>
        </DialogHeader>

        {mode === "create" ? (
          <p className="rounded-md border border-border bg-background/60 px-3 py-2 font-mono text-sm text-secondary-foreground">
            {registryCreateScopeLine(entityLabels, siteId, lineId)}
          </p>
        ) : null}

        <RegistryTagFormFields
          form={form}
          submitting={submitting}
          onPatch={patch}
        />

        {(clientIssues.length > 0 || error) && (
          <div className="mt-3 rounded-md border border-rose-500/40 bg-rose-500/10 px-3 py-2 text-sm text-rose-200">
            {error ? (
              <p>
                <span className="mono font-mono tabular-nums">{error.code}</span>
                {" · "}
                {error.message}
              </p>
            ) : null}
            <ul className="mt-1 list-inside list-disc text-sm">
              {[...clientIssues, ...(error?.fieldErrors ?? [])].map((item) => (
                <li key={`${item.field}:${item.message}`}>
                  <span className="mono font-mono">{item.field}</span>: {item.message}
                </li>
              ))}
            </ul>
          </div>
        )}

        <DialogFooter>
          <Button variant="secondary" onClick={() => onOpenChange(false)}>
            Cancel
          </Button>
          <CommandButtonWithInfo termId="registry.save-tag">
            <Button onClick={handleSubmit} disabled={submitting}>
              {submitting ? "Saving…" : mode === "create" ? "Create" : "Save"}
            </Button>
          </CommandButtonWithInfo>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  );
}
