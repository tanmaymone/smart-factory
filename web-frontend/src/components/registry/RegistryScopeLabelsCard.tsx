"use client";

import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import {
  RegistryScopeLabelsForm,
  type SavedEntityLabels,
} from "@/components/registry/RegistryScopeLabelsForm";

type Props = {
  siteId: string;
  siteLabel: string;
  lineLabel: string;
  disabled?: boolean;
  onSaved: (labels: SavedEntityLabels) => Promise<void>;
};

export function RegistryScopeLabelsCard({
  siteId,
  siteLabel,
  lineLabel,
  disabled,
  onSaved,
}: Props) {
  return (
    <Card>
      <CardHeader>
        <CardTitle>Scope settings</CardTitle>
      </CardHeader>
      <CardContent>
        <RegistryScopeLabelsForm
          siteId={siteId}
          siteLabel={siteLabel}
          lineLabel={lineLabel}
          disabled={disabled}
          onSaved={onSaved}
        />
      </CardContent>
    </Card>
  );
}