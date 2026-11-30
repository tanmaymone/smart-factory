import { probeResultCopy } from "@/lib/onboardingApi";
import type { OnboardingProbeResponse } from "@/lib/types";

export function ProbeOutcomeAlert({ body }: { body: OnboardingProbeResponse | null }) {
  if (body == null || (body.reachable === true && body.error == null)) {
    return null;
  }
  const copy = probeResultCopy(body);
  return (
    <div
      className="rounded-md border border-rose-500/40 bg-rose-950/40 px-3 py-2 text-sm text-rose-100"
      role="alert"
    >
      {body.errorCode ? (
        <p className="font-mono text-sm tabular-nums text-rose-300">{body.errorCode}</p>
      ) : null}
      <p>{copy}</p>
      {body.security?.serverCertThumbprint ? (
        <p className="mt-1 font-mono text-sm tabular-nums text-muted-foreground">
          Server cert SHA-256: {body.security.serverCertThumbprint}
        </p>
      ) : null}
      {body.security?.negotiatedPolicy ? (
        <p className="font-mono text-sm text-muted-foreground">Policy: {body.security.negotiatedPolicy}</p>
      ) : null}
    </div>
  );
}