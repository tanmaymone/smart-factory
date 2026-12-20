"use client";

import { useCallback, useState } from "react";
import Link from "next/link";
import { useRouter, useSearchParams } from "next/navigation";
import { useAuth } from "@/components/AuthProvider";
import { Button } from "@/components/ui/button";
import { CommandButtonWithInfo } from "@/components/help/CommandButtonWithInfo";
import { PageTitleWithInfo } from "@/components/help/PageTitleWithInfo";
import { LabelWithInfo } from "@/components/help/LabelWithInfo";
import { Input } from "@/components/ui/input";
import { sanitizeFieldNextPath } from "@/lib/fieldAuthPaths";
import {
  fieldAuthChallenge,
  fieldAuthVerify,
  parseLogbookError,
  registerOptions,
  registerVerify,
} from "@/lib/logbookApi";
import {
  credentialToAssertionPayload,
  credentialToRegistrationPayload,
  isWebAuthnAvailable,
  webAuthnCreateCredential,
  webAuthnGetAssertion,
} from "@/lib/webauthnBrowser";

export function FieldSignInView() {
  const router = useRouter();
  const searchParams = useSearchParams();
  const { state, refresh } = useAuth();
  const enrollToken = searchParams.get("enroll")?.trim() ?? "";
  const nextPath = sanitizeFieldNextPath(searchParams.get("next"));
  const [actorId, setActorId] = useState("");
  const [status, setStatus] = useState<"idle" | "working" | "error">("idle");
  const [message, setMessage] = useState<string | null>(null);

  const afterAuth = useCallback(async () => {
    await refresh();
    router.replace(nextPath);
  }, [nextPath, refresh, router]);

  const runSignIn = async () => {
    if (!isWebAuthnAvailable()) {
      setStatus("error");
      setMessage("WebAuthn passkeys/biometrics are not available on this browser or insecure origin.");
      return;
    }
    setStatus("working");
    setMessage(null);
    try {
      const challenge = await fieldAuthChallenge(actorId.trim() || undefined);
      const credential = await webAuthnGetAssertion({
        challenge: challenge.challenge,
        rpId: challenge.rpId,
        timeout: challenge.timeout,
        allowCredentials: challenge.allowCredentials,
      });
      const payload = credentialToAssertionPayload(credential);
      await fieldAuthVerify({
        challengeId: challenge.challengeId,
        ...payload,
      });
      await afterAuth();
    } catch (err) {
      setStatus("error");
      if (err instanceof DOMException && err.name === "NotAllowedError") {
        setMessage("Biometric prompt was cancelled — tap Try again.");
      } else if (err && typeof err === "object" && "code" in err) {
        setMessage(parseLogbookError(err).message);
      } else {
        setMessage(err instanceof Error ? err.message : "Sign-in failed");
      }
    } finally {
      setStatus("idle");
    }
  };

  const runEnroll = async () => {
    if (!enrollToken) return;
    if (!isWebAuthnAvailable()) {
      setStatus("error");
      setMessage("WebAuthn is required to enroll this device.");
      return;
    }
    setStatus("working");
    setMessage(null);
    try {
      const options = await registerOptions(enrollToken);
      const credential = await webAuthnCreateCredential(options);
      const reg = credentialToRegistrationPayload(credential);
      await registerVerify({
        enrollmentToken: enrollToken,
        label: "Field phone",
        ...reg,
      });
      setMessage("Device enrolled. Unlock with biometrics to continue.");
      router.replace("/round/sign-in");
    } catch (err) {
      setStatus("error");
      setMessage(err instanceof Error ? err.message : "Enrollment failed");
    } finally {
      setStatus("idle");
    }
  };

  return (
    <div className="flex flex-col gap-6">
      <div>
        <PageTitleWithInfo termId="round.sign-in.title" variant="field">
          <h1 className="font-display text-2xl font-semibold uppercase tracking-wide text-amber-400">
            Operator sign-in
          </h1>
        </PageTitleWithInfo>
        <p className="mt-2 text-sm text-zinc-400">
          Biometric unlock is required before entering round readings. Face camera fallback is not
          configured in this release.
        </p>
      </div>

      {state.status === "authenticated" ? (
        <div className="rounded-md border border-zinc-700 bg-zinc-900 p-4">
          <p className="text-sm text-zinc-300">
            Signed in as <span className="font-medium">{state.user.displayName}</span>.
          </p>
          <div className="mt-4 flex flex-col gap-2">
            <Button type="button" className="min-h-12" onClick={() => void runSignIn()}>
              Refresh biometric step-up
            </Button>
            <Button type="button" variant="secondary" className="min-h-12 border-zinc-600" asChild>
              <Link href="/round">Continue to scanner</Link>
            </Button>
          </div>
        </div>
      ) : null}

      {enrollToken ? (
        <CommandButtonWithInfo
          termIds={["field.enroll-phone", "auth.enrollment-token"]}
          variant="field"
        >
          <Button
            type="button"
            className="min-h-12 w-full"
            disabled={status === "working"}
            onClick={() => void runEnroll()}
          >
            Enroll this phone
          </Button>
        </CommandButtonWithInfo>
      ) : (
        <>
          <div className="flex flex-col gap-1.5">
            <LabelWithInfo termId="auth.user-id" htmlFor="field-actor-id" variant="field" labelClassName="text-sm text-zinc-400">
              Actor ID (optional)
            </LabelWithInfo>
            <Input
              id="field-actor-id"
              value={actorId}
              onChange={(e) => setActorId(e.target.value)}
              className="min-h-12 border-zinc-700 bg-zinc-900"
              placeholder="operator@factory.com"
            />
          </div>
          <CommandButtonWithInfo
            termIds={["field.biometric-unlock", "logbook.field.webauthn-stepup"]}
            variant="field"
          >
            <Button
              type="button"
              className="min-h-12 w-full bg-amber-500 text-zinc-950 hover:bg-amber-400"
              disabled={status === "working"}
              onClick={() => void runSignIn()}
            >
              Unlock with biometrics
            </Button>
          </CommandButtonWithInfo>
        </>
      )}

      {message ? (
        <p className="text-sm text-amber-300" role="alert">
          {message}
        </p>
      ) : null}
    </div>
  );
}