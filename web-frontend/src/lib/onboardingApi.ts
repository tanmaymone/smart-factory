import type { OnboardingProbeRequest, OnboardingProbeResponse } from "@/lib/types";

export type ProbeFieldError = { field: string; message: string; code?: string };

export type ParsedProbeError = {
  status: number;
  code: string;
  message: string;
  fieldErrors: ProbeFieldError[];
};

const FIELD_CODES = [
  "ENDPOINT_URL_INVALID",
  "SECURITY_MODE_UNSUPPORTED",
  "NODE_IDS_LIMIT_EXCEEDED",
  "NODE_ID_TOO_LONG",
] as const;

export function parseProbeError(payload: unknown, status: number): ParsedProbeError {
  const body =
    payload != null && typeof payload === "object"
      ? (payload as { code?: unknown; message?: unknown; fieldErrors?: unknown })
      : {};
  const fieldErrors = Array.isArray(body.fieldErrors)
    ? body.fieldErrors.flatMap((item) => {
        if (item == null || typeof item !== "object") {
          return [];
        }
        const row = item as { field?: unknown; message?: unknown; code?: unknown };
        const code = typeof row.code === "string" ? row.code : undefined;
        return [
          {
            field: typeof row.field === "string" ? row.field : "",
            message: typeof row.message === "string" ? row.message : code ?? "invalid",
            code,
          },
        ];
      })
    : [];
  const fromField = fieldErrors.find((item) =>
    item.code != null && (FIELD_CODES as readonly string[]).includes(item.code),
  );
  const top = typeof body.code === "string" ? body.code : "";
  const code = status === 422 && fromField?.code ? fromField.code : top || "UNKNOWN";
  return {
    status,
    code,
    message: typeof body.message === "string" ? body.message : code,
    fieldErrors,
  };
}

export function probeErrorCopy(error: ParsedProbeError): string {
  if (error.status === 403 && error.code === "FORBIDDEN") {
    return "Your account does not have permission to run OPC UA probes.";
  }
  if (error.status === 401) {
    return "Sign in with an ONBOARDING_ADMIN account to run probes.";
  }
  if (error.code === "PROBE_DISABLED") {
    return "Enable app.onboarding.probe-enabled on central and the edge.";
  }
  if (error.code === "EDGE_UNREACHABLE") {
    return "The edge process did not answer. Check EDGE_BASE_URL.";
  }
  if (error.code === "PROBE_IN_PROGRESS") {
    return "A probe is already running. Retry this chunk.";
  }
  return error.message;
}

export function isStep2Pass(body: OnboardingProbeResponse | null): boolean {
  return body != null && body.reachable === true && body.error == null;
}

const PROBE_SECURITY_CODES = new Set([
  "PKI_CONFIG_INVALID",
  "POLICY_MISMATCH",
  "SERVER_CERT_UNTRUSTED",
  "CLIENT_CERT_REJECTED",
  "USER_AUTH_REJECTED",
]);

export function probeResultCopy(body: OnboardingProbeResponse): string {
  if (body.errorCode && PROBE_SECURITY_CODES.has(body.errorCode)) {
    if (body.errorCode === "SERVER_CERT_UNTRUSTED") {
      const thumb = body.security?.serverCertThumbprint?.trim();
      if (thumb) {
        return `Server certificate is not in the edge trust store (SHA-256 ${thumb}). Trust or replace it via the plant PKI directory before retrying.`;
      }
      return "Server certificate is not trusted. Add it under OPC_UA_PKI_DIR trusted/certs or promote the rejected cert on the edge.";
    }
    if (body.errorCode === "PKI_CONFIG_INVALID") {
      return "OPC UA PKI is missing or unreadable on the edge. Set OPC_UA_PKI_DIR with client cert, key, and trusted/certs before Sign or SignAndEncrypt probes.";
    }
    if (body.errorCode === "POLICY_MISMATCH") {
      return "The server did not advertise an endpoint matching the selected security mode and policy.";
    }
    if (body.errorCode === "CLIENT_CERT_REJECTED") {
      return "The OPC UA server rejected the edge client certificate.";
    }
    if (body.errorCode === "USER_AUTH_REJECTED") {
      return "The OPC UA server rejected the configured user identity.";
    }
  }
  return body.error?.trim() || "The probe did not complete successfully.";
}

export async function postOnboardingProbe(
  body: OnboardingProbeRequest,
  signal?: AbortSignal,
): Promise<
  | { ok: true; body: OnboardingProbeResponse }
  | { ok: false; error: ParsedProbeError }
> {
  const response = await fetch("/api/onboarding/probe", {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    credentials: "same-origin",
    body: JSON.stringify(body),
    signal,
    cache: "no-store",
  });
  const payload: unknown = await response.json().catch(() => null);
  if (!response.ok) {
    return { ok: false, error: parseProbeError(payload, response.status) };
  }
  return { ok: true, body: payload as OnboardingProbeResponse };
}
