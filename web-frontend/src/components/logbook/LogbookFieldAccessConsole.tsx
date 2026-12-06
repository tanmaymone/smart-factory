"use client";

import Link from "next/link";
import { useEffect, useState } from "react";
import { useSearchParams } from "next/navigation";
import {
  ConsoleHeader,
  ConsoleHeaderFallback,
} from "@/components/ConsoleHeader";
import { ConsolePageTitle } from "@/components/ConsolePageTitle";
import { LogbookConsoleNav } from "@/components/logbook/LogbookConsoleNav";
import { Button } from "@/components/ui/button";
import { useRegistryCatalogSelection } from "@/hooks/useRegistryCatalogSelection";
import { useAuth } from "@/components/AuthProvider";
import { canAdminLogbook } from "@/lib/authPolicy";
import {
  fetchActorFieldCredentials,
  issueEnrollmentToken,
  listAccessActors,
  revokeFieldCredential,
} from "@/lib/logbookApi";
import type { AccessActorResponse, ActorFieldCredentialsResponse } from "@/lib/logbookTypes";

export function LogbookFieldAccessConsole() {
  const searchParams = useSearchParams();
  const { catalog, catalogLoading, selection, replaceSelection } = useRegistryCatalogSelection();
  const { state } = useAuth();
  const role = state.status === "authenticated" ? state.user.role : null;
  const admin = canAdminLogbook(role);
  const [actors, setActors] = useState<AccessActorResponse[]>([]);
  const [selectedId, setSelectedId] = useState("");
  const [details, setDetails] = useState<ActorFieldCredentialsResponse | null>(null);
  const [issuedUrl, setIssuedUrl] = useState<string | null>(null);
  const [qrDataUrl, setQrDataUrl] = useState<string | null>(null);
  const [message, setMessage] = useState<string | null>(null);

  const qs =
    selection.siteId && selection.lineId
      ? `?siteId=${encodeURIComponent(selection.siteId)}&lineId=${encodeURIComponent(selection.lineId)}`
      : "";

  useEffect(() => {
    if (!admin) return;
    void listAccessActors()
      .then((rows) => {
        setActors(rows);
        const preselect = searchParams.get("actorId")?.trim() ?? "";
        if (preselect) setSelectedId(preselect);
      })
      .catch((err) => setMessage(err instanceof Error ? err.message : "Failed to load actors"));
  }, [admin, searchParams]);

  useEffect(() => {
    if (!selectedId) return;
    void fetchActorFieldCredentials(selectedId)
      .then(setDetails)
      .catch((err) => setMessage(err instanceof Error ? err.message : "Failed to load credentials"));
  }, [selectedId]);

  useEffect(() => {
    if (!issuedUrl) return;
    let cancelled = false;
    void (async () => {
      const { QRCodeWriter, BarcodeFormat } = await import("@zxing/library");
      const matrix = new QRCodeWriter().encode(issuedUrl, BarcodeFormat.QR_CODE, 200, 200, new Map());
      const size = matrix.getWidth();
      const canvas = document.createElement("canvas");
      canvas.width = size;
      canvas.height = size;
      const ctx = canvas.getContext("2d");
      if (!ctx) return;
      ctx.fillStyle = "#ffffff";
      ctx.fillRect(0, 0, size, size);
      ctx.fillStyle = "#000000";
      for (let y = 0; y < size; y++) {
        for (let x = 0; x < size; x++) {
          if (matrix.get(x, y)) ctx.fillRect(x, y, 1, 1);
        }
      }
      if (!cancelled) setQrDataUrl(canvas.toDataURL("image/png"));
    })();
    return () => {
      cancelled = true;
    };
  }, [issuedUrl]);

  if (!admin) {
    return (
      <div className="rounded-md border border-border bg-card p-6 text-sm text-muted-foreground">
        Admin access required for field credential enrollment.
      </div>
    );
  }

  const issueToken = async () => {
    if (!selectedId) return;
    const created = await issueEnrollmentToken(selectedId);
    setQrDataUrl(null);
    setIssuedUrl(created.enrollmentUrl);
    setMessage(`Token issued (prefix ${created.tokenPrefix}). Scan on operator phone.`);
    const refreshed = await fetchActorFieldCredentials(selectedId);
    setDetails(refreshed);
  };

  return (
    <div className="flex flex-col gap-4">
      {catalogLoading ? (
        <ConsoleHeaderFallback />
      ) : (
        <ConsoleHeader
          catalog={catalog}
          siteId={selection.siteId}
          lineId={selection.lineId}
          onSiteChange={(siteId) => replaceSelection(siteId, selection.lineId)}
          onLineChange={(lineId) => replaceSelection(selection.siteId, lineId)}
          showStream={false}
        />
      )}
      <ConsolePageTitle>Field access</ConsolePageTitle>
      <LogbookConsoleNav />
      <p className="text-sm text-muted-foreground">
        <Link href={`/access${qs}`} className="text-foreground underline-offset-2 hover:underline">
          Create / manage actors
        </Link>
      </p>
      <label className="flex max-w-md flex-col gap-1 text-sm text-muted-foreground">
        Operator actor
        <select
          className="rounded-md border border-border bg-card px-2 py-2 text-foreground"
          value={selectedId}
          onChange={(e) => {
            setSelectedId(e.target.value);
            setDetails(null);
            setIssuedUrl(null);
            setQrDataUrl(null);
          }}
        >
          <option value="">Select actor…</option>
          {actors.map((a) => (
            <option key={a.actorId} value={a.actorId} disabled={!a.enabled}>
              {a.displayName} ({a.actorId})
            </option>
          ))}
        </select>
      </label>
      <Button type="button" size="sm" disabled={!selectedId} onClick={() => void issueToken()}>
        Issue enrollment token / QR
      </Button>
      {issuedUrl ? (
        <div className="rounded-md border border-border bg-card p-4 text-sm">
          <p className="break-all font-mono text-compact">{issuedUrl}</p>
          {qrDataUrl ? (
            /* eslint-disable-next-line @next/next/no-img-element */
            <img src={qrDataUrl} alt="Enrollment QR" className="mt-3 w-48 rounded border bg-white p-2" />
          ) : null}
        </div>
      ) : null}
      {message ? <p className="text-sm text-muted-foreground">{message}</p> : null}
      {details ? (
        <div className="rounded-md border border-border bg-card p-4 text-sm">
          <p className="font-medium text-foreground">WebAuthn credentials</p>
          <ul className="mt-2 space-y-2">
            {details.webauthnCredentials.map((cred) => (
              <li key={cred.id} className="flex items-center justify-between gap-2">
                <span>{cred.label ?? cred.credentialIdBase64Url.slice(0, 12)}</span>
                <Button
                  type="button"
                  size="sm"
                  variant="ghost"
                  onClick={() =>
                    void revokeFieldCredential(details.actorId, cred.id).then(() =>
                      fetchActorFieldCredentials(details.actorId).then(setDetails),
                    )
                  }
                >
                  Revoke
                </Button>
              </li>
            ))}
          </ul>
        </div>
      ) : null}
    </div>
  );
}