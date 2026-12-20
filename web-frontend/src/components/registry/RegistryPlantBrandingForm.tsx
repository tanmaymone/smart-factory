"use client";

import { useEffect, useState } from "react";
import { CommandButtonWithInfo } from "@/components/help/CommandButtonWithInfo";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import {
  deleteSiteLogo,
  fetchSiteBranding,
  siteLogoUrl,
  updateSiteBranding,
  uploadSiteLogo,
} from "@/lib/reportApi";

type Props = { siteId: string; fallbackPlantName?: string };

export function RegistryPlantBrandingForm({ siteId, fallbackPlantName }: Props) {
  const [plantName, setPlantName] = useState("");
  const [logoPresent, setLogoPresent] = useState(false);
  const [message, setMessage] = useState<string | null>(null);

  useEffect(() => {
    void fetchSiteBranding(siteId)
      .then((b) => {
        setPlantName(b.storedPlantDisplayName ?? fallbackPlantName ?? b.plantName);
        setLogoPresent(b.logoPresent);
      })
      .catch((err) => setMessage(err instanceof Error ? err.message : "Load failed"));
  }, [fallbackPlantName, siteId]);

  const save = async () => {
    setMessage(null);
    try {
      const b = await updateSiteBranding(siteId, { plantDisplayName: plantName });
      setLogoPresent(b.logoPresent);
      setMessage("Branding saved");
    } catch (err) {
      setMessage(err instanceof Error ? err.message : "Save failed");
    }
  };

  return (
    <div className="space-y-3 border-t border-border pt-4">
      <p className="text-xs font-medium text-muted-foreground">Plant branding (reports)</p>
      <Input value={plantName} onChange={(e) => setPlantName(e.target.value)} placeholder="Plant display name" />
      {logoPresent ? (
        // eslint-disable-next-line @next/next/no-img-element
        <img src={siteLogoUrl(siteId)} alt="" className="h-16 w-16 object-contain border border-border" />
      ) : null}
      <div className="flex flex-wrap gap-2">
        <CommandButtonWithInfo termId="registry.save-branding">
          <Button type="button" size="sm" onClick={() => void save()}>
            Save branding
          </Button>
        </CommandButtonWithInfo>
        <label className="text-sm">
          <span className="sr-only">Upload logo</span>
          <input
            type="file"
            accept="image/png,image/jpeg"
            className="text-xs"
            onChange={(e) => {
              const file = e.target.files?.[0];
              if (!file) return;
              void uploadSiteLogo(siteId, file)
                .then(() => setLogoPresent(true))
                .catch((err) => setMessage(err instanceof Error ? err.message : "Upload failed"));
            }}
          />
        </label>
        {logoPresent ? (
          <Button
            type="button"
            size="sm"
            variant="secondary"
            onClick={() =>
              void deleteSiteLogo(siteId).then(() => setLogoPresent(false))
            }
          >
            Remove logo
          </Button>
        ) : null}
      </div>
      {message ? <p className="text-xs text-muted-foreground">{message}</p> : null}
    </div>
  );
}