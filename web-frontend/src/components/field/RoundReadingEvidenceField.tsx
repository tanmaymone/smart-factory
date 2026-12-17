"use client";

import { useRef } from "react";
import { Button } from "@/components/ui/button";

export type EvidenceRefOption = { evidenceRef: string; label: string };

type Props = {
  label: string;
  previewUrl: string | null;
  reuseOptions: EvidenceRefOption[];
  onCapture: (file: File) => void;
  onRetake: () => void;
  onReuse: (evidenceRef: string) => void;
  blockedMessage?: string | null;
};

export function RoundReadingEvidenceField({
  label,
  previewUrl,
  reuseOptions,
  onCapture,
  onRetake,
  onReuse,
  blockedMessage,
}: Props) {
  const inputRef = useRef<HTMLInputElement>(null);

  return (
    <div className="flex flex-col gap-1.5 border border-zinc-800 bg-zinc-950/50 p-2">
      <span className="text-xs font-medium text-zinc-400">{label}</span>
      {previewUrl ? (
        // eslint-disable-next-line @next/next/no-img-element
        <img src={previewUrl} alt="" className="max-h-28 w-full border border-border object-contain" />
      ) : (
        <span className="text-xs text-muted-foreground">Photo required before submit.</span>
      )}
      <input
        ref={inputRef}
        type="file"
        accept="image/*"
        capture="environment"
        className="sr-only"
        onChange={(e) => {
          const file = e.target.files?.[0];
          if (file) onCapture(file);
          e.target.value = "";
        }}
      />
      <div className="flex flex-wrap gap-2">
        <Button type="button" size="sm" variant="secondary" onClick={() => inputRef.current?.click()}>
          {previewUrl ? "Replace photo" : "Capture photo"}
        </Button>
        {previewUrl ? (
          <Button type="button" size="sm" variant="ghost" onClick={onRetake}>
            Retake
          </Button>
        ) : null}
      </div>
      {reuseOptions.length > 0 ? (
        <div className="flex flex-wrap gap-1">
          {reuseOptions.map((opt) => (
            <Button key={opt.evidenceRef} type="button" size="sm" variant="secondary" onClick={() => onReuse(opt.evidenceRef)}>
              Reuse {opt.label}
            </Button>
          ))}
        </div>
      ) : null}
      {blockedMessage ? <span className="text-xs text-amber-400">{blockedMessage}</span> : null}
    </div>
  );
}