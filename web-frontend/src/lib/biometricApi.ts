import type { AuthErrorResponse, AuthUser } from "@/lib/types";
import type { WebAuthnRegisterOptionsLike } from "@/lib/webauthnBrowser";

function parseAuthError(payload: unknown): AuthErrorResponse {
  if (payload == null || typeof payload !== "object") {
    return { code: "UNKNOWN", message: "Request failed", fieldErrors: [] };
  }
  const body = payload as Partial<AuthErrorResponse>;
  return {
    code: typeof body.code === "string" ? body.code : "UNKNOWN",
    message: typeof body.message === "string" ? body.message : "Request failed",
    fieldErrors: Array.isArray(body.fieldErrors) ? body.fieldErrors : [],
  };
}

async function authJson<T>(
  path: string,
  init?: RequestInit,
): Promise<{ ok: true; data: T } | { ok: false; status: number; error: AuthErrorResponse }> {
  const response = await fetch(path, { credentials: "same-origin", cache: "no-store", ...init });
  const payload: unknown = await response.json().catch(() => null);
  if (response.ok) {
    return { ok: true, data: payload as T };
  }
  return { ok: false, status: response.status, error: parseAuthError(payload) };
}

export type LoginMethod = "PASSWORD" | "WEBAUTHN" | "FACE";

export async function fetchLoginMethods(actorId: string) {
  return authJson<{ actorId: string; methods: LoginMethod[] }>("/api/auth/login/methods", {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify({ actorId }),
  });
}

export type WebAuthnChallengeResponse = {
  challengeId: string;
  challenge: string;
  rpId: string;
  timeout: number;
  userVerification: string;
  allowCredentials: Array<{ type: string; id: string; transports?: string[] }>;
  challengeExpiresAt: string;
};

export async function consoleWebAuthnChallenge(actorId?: string) {
  return authJson<WebAuthnChallengeResponse>("/api/auth/webauthn/challenge", {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify(actorId ? { actorId } : {}),
  });
}

export async function consoleWebAuthnVerify(body: Record<string, unknown>) {
  return authJson<AuthUser>("/api/auth/webauthn/verify", {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify(body),
  });
}

export async function consoleFaceChallenge(actorId: string) {
  return authJson<{ challengeId: string; challengeExpiresAt: string }>("/api/auth/face/challenge", {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify({ actorId }),
  });
}

export async function consoleFaceVerify(challengeId: string, image: Blob) {
  const form = new FormData();
  form.append("challengeId", challengeId);
  form.append("image", image, "capture.jpg");
  const response = await fetch("/api/auth/face/verify", {
    method: "POST",
    credentials: "same-origin",
    body: form,
    cache: "no-store",
  });
  const payload: unknown = await response.json().catch(() => null);
  if (response.ok) {
    return { ok: true as const, data: payload as AuthUser };
  }
  return { ok: false as const, status: response.status, error: parseAuthError(payload) };
}

export async function enrollInspect(enrollmentToken: string) {
  return authJson<{ purpose: string; expiresAt: string }>("/api/auth/enroll/inspect", {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify({ enrollmentToken }),
  });
}

export async function enrollWebAuthnOptions(enrollmentToken: string) {
  return authJson<WebAuthnRegisterOptionsLike>("/api/auth/enroll/webauthn/options", {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify({ enrollmentToken }),
  });
}

export async function enrollWebAuthnVerify(body: Record<string, unknown>) {
  return authJson<{ enrolled: boolean }>("/api/auth/enroll/webauthn/verify", {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify(body),
  });
}

export async function enrollFace(enrollmentToken: string, image: Blob) {
  const form = new FormData();
  form.append("enrollmentToken", enrollmentToken);
  form.append("image", image, "enroll.jpg");
  const response = await fetch("/api/auth/enroll/face", {
    method: "POST",
    credentials: "same-origin",
    body: form,
    cache: "no-store",
  });
  const payload: unknown = await response.json().catch(() => null);
  if (response.ok) {
    return { ok: true as const, data: payload as { enrolled: boolean } };
  }
  return { ok: false as const, status: response.status, error: parseAuthError(payload) };
}

export type BiometricCredentialsResponse = {
  webauthn: Array<{
    id: string;
    label?: string | null;
    createdAt: string;
    lastUsedAt?: string | null;
  }>;
  hasFaceReference: boolean;
};

export type EnrollmentTokenSummary = {
  id: string;
  purpose: string;
  tokenPrefix: string;
  expiresAt: string;
  createdAt: string;
};

export async function listBiometricCredentials(actorId: string) {
  return authJson<BiometricCredentialsResponse>(
    `/api/access/actors/${encodeURIComponent(actorId)}/biometric/credentials`,
  );
}

export async function listEnrollmentTokens(actorId: string) {
  return authJson<EnrollmentTokenSummary[]>(
    `/api/access/actors/${encodeURIComponent(actorId)}/biometric/enrollment-tokens`,
  );
}

export async function issueBiometricEnrollmentToken(
  actorId: string,
  body: { purpose: "WEBAUTHN" | "FACE"; target?: "CONSOLE" | "FIELD"; ttlSeconds?: number },
) {
  return authJson<{
    id: string;
    purpose: string;
    tokenPrefix: string;
    enrollmentToken: string;
    enrollUrl: string;
    expiresAt: string;
  }>(`/api/access/actors/${encodeURIComponent(actorId)}/biometric/enrollment-tokens`, {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify(body),
  });
}

export async function revokeBiometricCredential(actorId: string, credentialId: string) {
  const response = await fetch(
    `/api/access/actors/${encodeURIComponent(actorId)}/biometric/credentials/${encodeURIComponent(credentialId)}`,
    { method: "DELETE", credentials: "same-origin" },
  );
  if (!response.ok && response.status !== 204) {
    const payload: unknown = await response.json().catch(() => null);
    return { ok: false as const, error: parseAuthError(payload) };
  }
  return { ok: true as const };
}

export async function revokeBiometricFace(actorId: string) {
  const response = await fetch(
    `/api/access/actors/${encodeURIComponent(actorId)}/biometric/face`,
    { method: "DELETE", credentials: "same-origin" },
  );
  if (!response.ok && response.status !== 204) {
    const payload: unknown = await response.json().catch(() => null);
    return { ok: false as const, error: parseAuthError(payload) };
  }
  return { ok: true as const };
}