"use client";

import { useEffect, useMemo, useState } from "react";
import {
  Dialog,
  DialogContent,
  DialogHeader,
  DialogTitle,
} from "@/components/ui/dialog";
import { Button } from "@/components/ui/button";
import { enrollmentUrlToQrSvg } from "@/lib/qrSvg";

type Props = {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  enrollmentUrl: string | null;
  expiresAt: string | null;
};

function enrollmentUrlWarnings(url: string): string[] {
  const warnings: string[] = [];
  try {
    const parsed = new URL(url);
    if (parsed.protocol !== "https:") {
      warnings.push("Enrollment URL is not HTTPS — phones may block WebAuthn or camera access.");
    }
    const host = parsed.hostname;
    if (/^\d{1,3}(\.\d{1,3}){3}$/.test(host)) {
      warnings.push("Enrollment URL uses a raw IPv4 host — use a trusted HTTPS hostname for field devices.");
    }
  } catch {
    warnings.push("Enrollment URL is not a valid absolute URL.");
  }
  return warnings;
}

export function EnrollmentHandoffModal({ open, onOpenChange, enrollmentUrl, expiresAt }: Props) {
  const [copied, setCopied] = useState(false);
  const [now, setNow] = useState(() => Date.now());

  useEffect(() => {
    if (!open || !expiresAt) return;
    const id = window.setInterval(() => setNow(Date.now()), 1000);
    return () => window.clearInterval(id);
  }, [expiresAt, open]);

  const qr = useMemo(
    () => (enrollmentUrl ? enrollmentUrlToQrSvg(enrollmentUrl, 280) : null),
    [enrollmentUrl],
  );

  const warnings = enrollmentUrl ? enrollmentUrlWarnings(enrollmentUrl) : [];

  const remainingMs = expiresAt ? new Date(expiresAt).getTime() - now : null;
  const remainingLabel =
    remainingMs == null
      ? null
      : remainingMs <= 0
        ? "Expired"
        : `${Math.floor(remainingMs / 60000)}m ${Math.floor((remainingMs % 60000) / 1000)}s`;

  const copyUrl = async () => {
    if (!enrollmentUrl) return;
    await navigator.clipboard.writeText(enrollmentUrl);
    setCopied(true);
    window.setTimeout(() => setCopied(false), 2000);
  };

  if (!enrollmentUrl) return null;

  return (
    <Dialog open={open} onOpenChange={onOpenChange}>
      <DialogContent className="max-w-md border-border bg-card">
        <DialogHeader>
          <DialogTitle className="font-display text-sm tracking-wide">Field enrollment handoff</DialogTitle>
        </DialogHeader>
        {warnings.length > 0 ? (
          <ul className="space-y-1 rounded-md border border-amber-500/40 bg-amber-500/10 p-3 text-sm text-amber-200">
            {warnings.map((w) => (
              <li key={w}>{w}</li>
            ))}
          </ul>
        ) : null}
        {remainingLabel ? (
          <p className="font-mono text-sm text-muted-foreground">Expires in {remainingLabel}</p>
        ) : null}
        {qr?.ok ? (
          <div
            className="mx-auto flex justify-center rounded-md border border-border bg-white p-4"
            dangerouslySetInnerHTML={{ __html: qr.svgMarkup }}
          />
        ) : (
          <p className="text-sm text-muted-foreground">
            QR could not be generated — use Copy URL below on the operator phone.
          </p>
        )}
        <p className="break-all font-mono text-xs text-muted-foreground">{enrollmentUrl}</p>
        <Button type="button" size="sm" onClick={() => void copyUrl()}>
          {copied ? "Copied" : "Copy URL"}
        </Button>
      </DialogContent>
    </Dialog>
  );
}