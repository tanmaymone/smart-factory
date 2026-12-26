"use client";

import { useCallback, useEffect, useState } from "react";
import { useRouter, useSearchParams } from "next/navigation";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { FaceCaptureButton } from "@/components/login/FaceCaptureButton";
import {
  consoleFaceChallenge,
  consoleFaceVerify,
  consoleWebAuthnChallenge,
  consoleWebAuthnVerify,
  enrollFace,
  enrollInspect,
  enrollWebAuthnOptions,
  enrollWebAuthnVerify,
  fetchLoginMethods,
  type LoginMethod,
} from "@/lib/biometricApi";
import { loginWithPassword, sanitizeNextPath } from "@/lib/authApi";
import { useAuth } from "@/components/AuthProvider";
import {
  credentialToAssertionPayload,
  credentialToRegistrationPayload,
  isWebAuthnAvailable,
  webAuthnCreateCredential,
  webAuthnGetAssertion,
} from "@/lib/webauthnBrowser";

export function LoginForm() {
  const enrollToken = useSearchParams().get("enroll")?.trim() ?? "";
  if (enrollToken) {
    return <LoginEnrollFlow enrollmentToken={enrollToken} />;
  }
  return <LoginSignInFlow />;
}

function LoginEnrollFlow({ enrollmentToken }: { enrollmentToken: string }) {
  const [purpose, setPurpose] = useState<string | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  useEffect(() => {
    let cancelled = false;
    void enrollInspect(enrollmentToken).then((result) => {
      if (cancelled) return;
      if (!result.ok) {
        setError(result.error.message);
        return;
      }
      setPurpose(result.data.purpose);
    });
    return () => {
      cancelled = true;
    };
  }, [enrollmentToken]);

  const runWebAuthnEnroll = async () => {
    if (!isWebAuthnAvailable()) {
      setError("WebAuthn is required to enroll this device.");
      return;
    }
    setBusy(true);
    setError(null);
    try {
      const optionsResult = await enrollWebAuthnOptions(enrollmentToken);
      if (!optionsResult.ok) throw new Error(optionsResult.error.message);
      const credential = await webAuthnCreateCredential(optionsResult.data);
      const reg = credentialToRegistrationPayload(credential);
      const verify = await enrollWebAuthnVerify({
        enrollmentToken,
        label: "Console device",
        id: reg.id,
        rawId: reg.rawId,
        type: reg.type,
        transports: reg.transports,
        response: reg.response,
      });
      if (!verify.ok) throw new Error(verify.error.message);
      setError(null);
      setPurpose(null);
      window.location.replace("/login?enrolled=1");
    } catch (err) {
      setError(err instanceof Error ? err.message : "Enrollment failed");
    } finally {
      setBusy(false);
    }
  };

  const runFaceEnroll = async (blob: Blob) => {
    setBusy(true);
    setError(null);
    const result = await enrollFace(enrollmentToken, blob);
    setBusy(false);
    if (!result.ok) {
      setError(result.error.message);
      return;
    }
    window.location.replace("/login?enrolled=1");
  };

  if (error && !purpose) {
    return <p className="text-sm text-rose-400">{error}</p>;
  }
  if (!purpose) {
    return <p className="text-sm text-muted-foreground">Checking enrollment link…</p>;
  }
  return (
    <div className="flex flex-col gap-3">
      <p className="text-sm text-muted-foreground">
        Complete {purpose === "FACE" ? "face" : "fingerprint"} enrollment for your account.
      </p>
      {purpose === "WEBAUTHN" ? (
        <Button type="button" disabled={busy} onClick={() => void runWebAuthnEnroll()}>
          {busy ? "Enrolling…" : "Register fingerprint / passkey"}
        </Button>
      ) : (
        <FaceCaptureButton label="Capture face reference" busy={busy} onCapture={runFaceEnroll} />
      )}
      {error ? <p className="text-sm text-rose-400">{error}</p> : null}
    </div>
  );
}

function LoginSignInFlow() {
  const [actorId, setActorId] = useState("");
  const [step, setStep] = useState<"actor" | "methods">("actor");
  const [methods, setMethods] = useState<LoginMethod[]>([]);
  const [password, setPassword] = useState("");
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);
  const searchParams = useSearchParams();
  const router = useRouter();
  const { refresh } = useAuth();

  const afterLogin = useCallback(async () => {
    await refresh();
    router.replace(sanitizeNextPath(searchParams.get("next")));
  }, [refresh, router, searchParams]);

  const loadMethods = async () => {
    const id = actorId.trim();
    if (!id) return;
    setBusy(true);
    setError(null);
    const result = await fetchLoginMethods(id);
    setBusy(false);
    if (!result.ok) {
      setError(result.error.message);
      return;
    }
    setMethods(result.data.methods);
    setStep("methods");
  };

  const onPassword = async (event: React.FormEvent) => {
    event.preventDefault();
    setBusy(true);
    setError(null);
    const result = await loginWithPassword({ actorId: actorId.trim(), password });
    setBusy(false);
    if (!result.ok) {
      setError(result.error.message);
      return;
    }
    await afterLogin();
  };

  const onWebAuthn = async () => {
    if (!isWebAuthnAvailable()) {
      setError("WebAuthn is not available on this browser.");
      return;
    }
    setBusy(true);
    setError(null);
    try {
      const challengeResult = await consoleWebAuthnChallenge(actorId.trim());
      if (!challengeResult.ok) throw new Error(challengeResult.error.message);
      const c = challengeResult.data;
      const credential = await webAuthnGetAssertion({
        challenge: c.challenge,
        rpId: c.rpId,
        timeout: c.timeout,
        allowCredentials: c.allowCredentials,
      });
      const payload = credentialToAssertionPayload(credential);
      const verify = await consoleWebAuthnVerify({
        challengeId: c.challengeId,
        ...payload,
      });
      if (!verify.ok) throw new Error(verify.error.message);
      await afterLogin();
    } catch (err) {
      if (err instanceof DOMException && err.name === "NotAllowedError") {
        setError("Biometric prompt was cancelled.");
      } else {
        setError(err instanceof Error ? err.message : "Sign-in failed");
      }
    } finally {
      setBusy(false);
    }
  };

  const onFace = async (blob: Blob) => {
    setBusy(true);
    setError(null);
    try {
      const challengeResult = await consoleFaceChallenge(actorId.trim());
      if (!challengeResult.ok) throw new Error(challengeResult.error.message);
      const verify = await consoleFaceVerify(challengeResult.data.challengeId, blob);
      if (!verify.ok) throw new Error(verify.error.message);
      await afterLogin();
    } catch (err) {
      setError(err instanceof Error ? err.message : "Face sign-in failed");
    } finally {
      setBusy(false);
    }
  };

  if (step === "actor") {
    return (
      <form
        onSubmit={(e) => {
          e.preventDefault();
          void loadMethods();
        }}
        className="flex flex-col gap-4"
      >
        <div className="flex flex-col gap-1.5">
          <Label htmlFor="actor-id">User ID</Label>
          <Input
            id="actor-id"
            value={actorId}
            onChange={(e) => setActorId(e.target.value)}
            autoComplete="username"
            disabled={busy}
          />
        </div>
        {error ? <p className="text-sm text-rose-400">{error}</p> : null}
        <Button type="submit" disabled={busy || !actorId.trim()}>
          {busy ? "Loading…" : "Continue"}
        </Button>
      </form>
    );
  }

  return (
    <div className="flex flex-col gap-4">
      <p className="text-sm text-muted-foreground">Sign in as {actorId.trim()}</p>
      {methods.includes("WEBAUTHN") ? (
        <Button type="button" disabled={busy} className="w-full" onClick={() => void onWebAuthn()}>
          {busy ? "Waiting…" : "Fingerprint / passkey"}
        </Button>
      ) : null}
      {methods.includes("FACE") ? (
        <FaceCaptureButton label="Face recognition" busy={busy} onCapture={onFace} />
      ) : null}
      {methods.includes("PASSWORD") ? (
        <form onSubmit={(e) => void onPassword(e)} className="flex flex-col gap-3 border-t border-border pt-3">
          <div className="flex flex-col gap-1.5">
            <Label htmlFor="password">Password</Label>
            <Input
              id="password"
              type="password"
              value={password}
              onChange={(e) => setPassword(e.target.value)}
              autoComplete="current-password"
              disabled={busy}
            />
          </div>
          <Button type="submit" disabled={busy || !password}>
            Sign in with password
          </Button>
        </form>
      ) : null}
      <Button type="button" variant="ghost" size="sm" disabled={busy} onClick={() => setStep("actor")}>
        Use a different user
      </Button>
      {error ? <p className="text-sm text-rose-400">{error}</p> : null}
    </div>
  );
}