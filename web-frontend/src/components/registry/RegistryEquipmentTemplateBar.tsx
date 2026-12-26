"use client";

import { useEffect, useRef, useState } from "react";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import {
  fetchEquipmentTemplateCatalog,
  fetchEquipmentTemplateJson,
  templateDownloadUrl,
} from "@/lib/onboardingCatalogApi";
import type { EquipmentTemplateSummary } from "@/lib/types";

const STARTER_TEMPLATE_KEY = "reactor";

export function RegistryEquipmentTemplateBar({
  siteId,
  lineId,
  endpointUrl,
  disabled,
  draftCount,
  onImportText,
}: {
  siteId: string;
  lineId: string;
  endpointUrl: string;
  disabled: boolean;
  draftCount: number;
  onImportText: (text: string) => void;
}) {
  const [template, setTemplate] = useState<EquipmentTemplateSummary | null>(null);
  const [busy, setBusy] = useState(false);
  const fileRef = useRef<HTMLInputElement>(null);

  useEffect(() => {
    void fetchEquipmentTemplateCatalog()
      .then((body) => {
        const starter =
          body.templates.find((row) => row.templateKey === STARTER_TEMPLATE_KEY) ??
          body.templates[0] ??
          null;
        setTemplate(starter);
      })
      .catch(() => setTemplate(null));
  }, []);

  const templateKey = template?.templateKey ?? STARTER_TEMPLATE_KEY;
  const blocked = disabled || busy || !template || !endpointUrl.trim();

  const loadJson = async () => {
    setBusy(true);
    try {
      const payload = await fetchEquipmentTemplateJson(templateKey, {
        siteId,
        lineId,
        endpointUrl,
      });
      onImportText(JSON.stringify(payload.tags, null, 2));
    } finally {
      setBusy(false);
    }
  };

  return (
    <div className="flex flex-col gap-2 rounded-md border border-border bg-background/50 p-3">
      <p className="text-compact uppercase tracking-wide text-muted-foreground">Equipment tag template</p>
      {template ? (
        <p className="text-sm text-foreground">{template.displayName}</p>
      ) : (
        <p className="text-sm text-muted-foreground">Loading starter template…</p>
      )}
      <div className="flex flex-wrap items-center gap-2">
        <Button
          type="button"
          size="sm"
          variant="secondary"
          disabled={blocked}
          onClick={() => {
            window.location.assign(
              templateDownloadUrl(templateKey, { siteId, lineId, endpointUrl, format: "csv" }),
            );
          }}
        >
          Download CSV
        </Button>
        <Button
          type="button"
          size="sm"
          variant="secondary"
          disabled={blocked}
          onClick={() => {
            window.location.assign(
              templateDownloadUrl(templateKey, { siteId, lineId, endpointUrl, format: "json" }),
            );
          }}
        >
          Download JSON
        </Button>
        <Button type="button" size="sm" disabled={blocked} onClick={() => void loadJson()}>
          Load into editor
        </Button>
        <Button
          type="button"
          size="sm"
          variant="secondary"
          disabled={disabled || busy}
          onClick={() => fileRef.current?.click()}
        >
          Upload file
        </Button>
        <input
          ref={fileRef}
          type="file"
          accept=".csv,.json,text/csv,application/json"
          className="hidden"
          onChange={async (event) => {
            const file = event.target.files?.[0];
            event.target.value = "";
            if (!file) return;
            onImportText(await file.text());
          }}
        />
      </div>
      <div className="flex flex-wrap gap-2 font-mono text-sm text-muted-foreground">
        <Badge variant="slate" className="border-border text-secondary-foreground">
          Parsed: {draftCount}
        </Badge>
        {template ? (
          <span>
            {template.tagCount} tags · {template.prosysReady ? "Prosys-ready" : "Generic"}
          </span>
        ) : null}
      </div>
    </div>
  );
}