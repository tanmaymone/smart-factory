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
    <div className="flex max-w-[14rem] items-center gap-1">
      <span
        className="min-w-0 flex-1 font-mono text-xs text-slate-300"
        title={address}
      >
        {display}
      </span>
      <Button
        type="button"
        variant="ghost"
        size="sm"
        className="h-7 w-7 shrink-0 px-0 text-slate-500 hover:text-slate-200"
        aria-label="Copy address"
        onClick={() => void onCopy()}
      >
        {copied ? <Check className="h-3.5 w-3.5 text-emerald-400" aria-hidden /> : <Copy className="h-3.5 w-3.5" aria-hidden />}
      </Button>
    </div>
  );
}