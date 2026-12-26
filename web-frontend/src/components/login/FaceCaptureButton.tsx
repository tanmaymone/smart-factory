"use client";

import { useCallback, useRef, useState } from "react";
import { Button } from "@/components/ui/button";

type Props = {
  label: string;
  busy?: boolean;
  onCapture: (blob: Blob) => void | Promise<void>;
};

export function FaceCaptureButton({ label, busy, onCapture }: Props) {
  const inputRef = useRef<HTMLInputElement>(null);
  const [localBusy, setLocalBusy] = useState(false);

  const onFile = useCallback(
    async (file: File | undefined) => {
      if (!file || busy || localBusy) return;
      if (!file.type.startsWith("image/")) return;
      setLocalBusy(true);
      try {
        await onCapture(file);
      } finally {
        setLocalBusy(false);
      }
    },
    [busy, localBusy, onCapture],
  );

  return (
    <>
      <input
        ref={inputRef}
        type="file"
        accept="image/jpeg,image/png"
        capture="user"
        className="hidden"
        onChange={(e) => void onFile(e.target.files?.[0])}
      />
      <Button
        type="button"
        variant="secondary"
        disabled={busy || localBusy}
        onClick={() => inputRef.current?.click()}
      >
        {localBusy ? "Processing…" : label}
      </Button>
    </>
  );
}