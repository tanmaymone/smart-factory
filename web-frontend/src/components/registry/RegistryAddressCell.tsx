"use client";

import { useState } from "react";
import { Check, Copy } from "lucide-react";
import { Button } from "@/components/ui/button";
import { middleTruncateExternalAddress } from "@/lib/externalAddressDisplay";

export function RegistryAddressCell({ address }: { address: string }) {
  const [copied, setCopied] = useState(false);
  const display = middleTruncateExternalAddress(address);

  const onCopy = async () => {
    try {
      await navigator.clipboard.writeText(address);
      setCopied(true);
      window.setTimeout(() => setCopied(false), 1500);
    } catch {
      setCopied(false);
    }
  };

  return (
    <div className="inline-flex items-center gap-1 whitespace-nowrap">
      <span className="font-mono text-sm text-secondary-foreground" title={address}>
        {display}
      </span>
      <Button
        type="button"
        variant="ghost"
        size="sm"
        className="h-6 w-6 shrink-0 px-0 text-muted-foreground hover:text-foreground"
        aria-label="Copy address"
        onClick={() => void onCopy()}
      >
        {copied ? <Check className="h-3.5 w-3.5 text-emerald-400" aria-hidden /> : <Copy className="h-3.5 w-3.5" aria-hidden />}
      </Button>
    </div>
  );
}