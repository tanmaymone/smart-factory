"use client";

import { useCallback, useEffect, useState } from "react";
import { CommandButtonWithInfo } from "@/components/help/CommandButtonWithInfo";
import { InfoDisclosure } from "@/components/help/InfoDisclosure";
import { LabelWithInfo } from "@/components/help/LabelWithInfo";
import { Button } from "@/components/ui/button";
import {
  issueBiometricEnrollmentToken,
  listBiometricCredentials,
  listEnrollmentTokens,
  revokeBiometricCredential,
  revokeBiometricFace,
  type BiometricCredentialsResponse,
  type EnrollmentTokenSummary,
} from "@/lib/biometricApi";
import type { AccessActorResponse } from "@/lib/logbookTypes";

type TargetDefault = "CONSOLE" | "FIELD";

type Props = {
  actors: AccessActorResponse[];
  selectedId: string;
  onSelectId: (id: string) => void;
  webAuthnTarget: TargetDefault;
  faceTarget: TargetDefault;
  onEnrollmentIssued?: (payload: { enrollUrl: string; expiresAt: string; purpose: "WEBAUTHN" | "FACE" }) => void;
};

export function BiometricCredentialPanel({
  actors,
  selectedId,
  onSelectId,
  webAuthnTarget,
  faceTarget,
  onEnrollmentIssued,
}: Props) {
  const [details, setDetails] = useState<BiometricCredentialsResponse | null>(null);
  const [tokens, setTokens] = useState<EnrollmentTokenSummary[]>([]);
  const [issuedUrl, setIssuedUrl] = useState<string | null>(null);
  const [message, setMessage] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  const reload = useCallback(async () => {
    if (!selectedId) return;
    const [cred, tok] = await Promise.all([
      listBiometricCredentials(selectedId),
      listEnrollmentTokens(selectedId),
    ]);
    if (cred.ok) setDetails(cred.data);
    if (tok.ok) setTokens(tok.data);
  }, [selectedId]);

  useEffect(() => {
    void reload();
  }, [reload]);

  const issue = async (purpose: "WEBAUTHN" | "FACE", target: TargetDefault) => {
    if (!selectedId) return;
    setBusy(true);
    setMessage(null);
    const result = await issueBiometricEnrollmentToken(selectedId, { purpose, target });
    setBusy(false);
    if (!result.ok) {
      setMessage(result.error.message);
      return;
    }
    setIssuedUrl(result.data.enrollUrl);
    onEnrollmentIssued?.({
      enrollUrl: result.data.enrollUrl,
      expiresAt: result.data.expiresAt,
      purpose,
    });
    setMessage(`Issued ${purpose} token (prefix ${result.data.tokenPrefix}).`);
    await reload();
  };

  return (
    <div className="flex flex-col gap-4 rounded-md border border-border bg-background p-4">
      <div className="flex flex-col gap-1.5">
        <LabelWithInfo termId="access.actor-id" htmlFor="bio-actor" labelClassName="text-sm font-medium">
          Operator / supervisor
        </LabelWithInfo>
        <select
          id="bio-actor"
          className="h-9 rounded-sm border border-border bg-card px-2 text-sm"
          value={selectedId}
          onChange={(e) => onSelectId(e.target.value)}
        >
          <option value="">Select actor</option>
          {actors.map((a) => (
            <option key={a.actorId} value={a.actorId}>
              {a.displayName} ({a.actorId})
            </option>
          ))}
        </select>
      </div>
      {selectedId ? (
        <>
          <div className="flex flex-wrap items-center gap-2">
            <Button type="button" size="sm" disabled={busy} onClick={() => void issue("WEBAUTHN", webAuthnTarget)}>
              Issue WebAuthn token
            </Button>
            <Button type="button" size="sm" disabled={busy} onClick={() => void issue("FACE", faceTarget)}>
              Issue face token
            </Button>
            <InfoDisclosure termIds={["auth.webauthn", "auth.face"]} className="h-6 w-6" />
          </div>
          {issuedUrl ? (
            <p className="break-all font-mono text-xs text-muted-foreground">{issuedUrl}</p>
          ) : null}
          <div className="text-sm">
            <p className="font-medium">WebAuthn credentials</p>
            <ul className="mt-1 list-inside list-disc text-muted-foreground">
              {details?.webauthn.map((c) => (
                <li key={c.id} className="flex flex-wrap items-center gap-2">
                  <span>{c.label ?? c.id}</span>
                  <CommandButtonWithInfo termId="access.revoke-credential" showDisclosure={false}>
                    <Button
                      type="button"
                      size="sm"
                      variant="secondary"
                      disabled={busy}
                      onClick={() =>
                        void revokeBiometricCredential(selectedId, c.id).then(() => reload())
                      }
                    >
                      Revoke
                    </Button>
                  </CommandButtonWithInfo>
                </li>
              )) ?? <li>None</li>}
            </ul>
            {details?.hasFaceReference ? (
              <CommandButtonWithInfo termId="access.revoke-credential" showDisclosure={false}>
                <Button
                  type="button"
                  size="sm"
                  variant="secondary"
                  className="mt-2"
                  disabled={busy}
                  onClick={() => void revokeBiometricFace(selectedId).then(() => reload())}
                >
                  Revoke face reference
                </Button>
              </CommandButtonWithInfo>
            ) : (
              <p className="mt-2 text-muted-foreground">No face reference</p>
            )}
          </div>
          <div className="text-sm">
            <p className="flex items-center gap-1 font-medium">
              Active enrollment tokens
              <InfoDisclosure termId="auth.enrollment-token" className="h-6 w-6 shrink-0" />
            </p>
            <ul className="mt-1 list-inside list-disc text-muted-foreground">
              {tokens.map((t) => (
                <li key={t.id}>
                  {t.purpose} · {t.tokenPrefix}…
                </li>
              ))}
              {tokens.length === 0 ? <li>None</li> : null}
            </ul>
          </div>
        </>
      ) : null}
      {message ? <p className="text-sm text-muted-foreground">{message}</p> : null}
    </div>
  );
}