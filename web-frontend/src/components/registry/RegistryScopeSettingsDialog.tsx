"use client";

import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogHeader,
  DialogTitle,
} from "@/components/ui/dialog";
import {
  RegistryScopeLabelsForm,
  type SavedEntityLabels,
} from "@/components/registry/RegistryScopeLabelsForm";
import { RegistryPlantBrandingForm } from "@/components/registry/RegistryPlantBrandingForm";
import { scopeSettingsDescription } from "@/lib/entityLabels";

type Props = {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  siteId: string;
  siteLabel: string;
  lineLabel: string;
  onSaved: (labels: SavedEntityLabels) => void | Promise<void>;
};

export function RegistryScopeSettingsDialog({
  open,
  onOpenChange,
  siteId,
  siteLabel,
  lineLabel,
  onSaved,
}: Props) {
  return (
    <Dialog open={open} onOpenChange={onOpenChange}>
      <DialogContent className="max-w-lg">
        <DialogHeader>
          <DialogTitle>Scope settings</DialogTitle>
          <DialogDescription>
            {scopeSettingsDescription({ siteLabel, lineLabel })}
          </DialogDescription>
        </DialogHeader>
        <RegistryScopeLabelsForm
          siteId={siteId}
          siteLabel={siteLabel}
          lineLabel={lineLabel}
          onSaved={onSaved}
        />
        <RegistryPlantBrandingForm siteId={siteId} />
      </DialogContent>
    </Dialog>
  );
}