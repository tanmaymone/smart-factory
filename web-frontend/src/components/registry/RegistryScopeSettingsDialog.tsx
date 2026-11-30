"use client";

import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogHeader,
  DialogTitle,
} from "@/components/ui/dialog";
import { RegistryScopeLabelsForm } from "@/components/registry/RegistryScopeLabelsForm";

type Props = {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  siteId: string;
  siteLabel: string;
  lineLabel: string;
  onSaved: () => void | Promise<void>;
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
          <DialogDescription>Site and line display words for the control room UI.</DialogDescription>
        </DialogHeader>
        <RegistryScopeLabelsForm
          siteId={siteId}
          siteLabel={siteLabel}
          lineLabel={lineLabel}
          onSaved={onSaved}
        />
      </DialogContent>
    </Dialog>
  );
}