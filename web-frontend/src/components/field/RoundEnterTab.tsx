"use client";

import { useMemo, useRef, useState } from "react";
import Link from "next/link";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import type { EquipmentByQrResponse } from "@/lib/logbookTypes";
import {
  submitRoundReadingsJson,
  submitRoundReadingsMultipart,
} from "@/lib/logbookApi";
import {
  evaluateRangeHint,
  filterBlankEntries,
} from "@/lib/roundQrGrant";

export function RoundEnterTab({
  equipment,
  qrToken,
}: {
  equipment: EquipmentByQrResponse;
  qrToken: string;
}) {
  const [values, setValues] = useState<Record<string, string>>({});
  const [evidence, setEvidence] = useState<File | null>(null);
  const [submissionId] = useState(() => crypto.randomUUID());
  const [status, setStatus] = useState<"idle" | "sending" | "ok" | "error">("idle");
  const [message, setMessage] = useState<string | null>(null);
  const fileRef = useRef<HTMLInputElement>(null);

  const entries = useMemo(
    () =>
      equipment.parameters
        .filter((p) => p.active)
        .map((p) => ({
          parameterId: p.id,
          valueText: values[p.id] ?? "",
          param: p,
        })),
    [equipment.parameters, values],
  );

  const submit = async () => {
    const nonBlank = filterBlankEntries(
      entries.map((e) => ({ parameterId: e.parameterId, valueText: e.valueText })),
    );
    if (nonBlank.length === 0) {
      setMessage("Enter at least one parameter value.");
      return;
    }
    setStatus("sending");
    setMessage(null);
    const payload = {
      equipmentId: equipment.id,
      submissionId,
      clientCapturedAt: new Date().toISOString(),
      entries: nonBlank,
    };
    const result = evidence
      ? await submitRoundReadingsMultipart(JSON.stringify(payload), evidence, submissionId)
      : await submitRoundReadingsJson(payload, submissionId);
  if (!result.ok) {
      setStatus("error");
      const stepUp =
        result.error.code.startsWith("ROUND_STEP_UP") || result.error.code === "CSRF_TOKEN_INVALID";
      setMessage(
        stepUp
          ? "Biometric step-up expired. Verify again to continue."
          : result.error.message,
      );
      return;
    }
    setStatus("ok");
    setMessage(`Saved ${result.body.insertedCount} reading(s).`);
    setValues({});
    setEvidence(null);
    if (fileRef.current) fileRef.current.value = "";
  };

  const stepUpLink = `/round/sign-in?reason=stepup&next=${encodeURIComponent(`/round/scan/${qrToken}`)}`;

  return (
    <div className="flex flex-col gap-4">
      {entries.map((row) => {
        const hint = evaluateRangeHint(row.valueText, row.param.minValue, row.param.maxValue);
        return (
          <label key={row.param.id} className="flex flex-col gap-1.5">
            <span className="text-sm font-medium text-zinc-200">
              {row.param.name}
              {row.param.unit ? ` (${row.param.unit})` : ""}
            </span>
            <Input
              className="min-h-12 border-zinc-700 bg-zinc-900 font-mono text-lg"
              inputMode="decimal"
              value={row.valueText}
              onChange={(e) => setValues((v) => ({ ...v, [row.param.id]: e.target.value }))}
            />
            {hint !== "ok" ? (
              <span className="text-xs text-amber-400">Value is outside configured range (submit still allowed).</span>
            ) : null}
          </label>
        );
      })}
      <label className="flex flex-col gap-1.5 text-sm text-zinc-400">
        Optional photo evidence
        <input
          ref={fileRef}
          type="file"
          accept="image/*"
          capture="environment"
          className="min-h-12 text-sm"
          onChange={(e) => setEvidence(e.target.files?.[0] ?? null)}
        />
      </label>
      <Button
        type="button"
        className="min-h-12 bg-amber-500 text-zinc-950 hover:bg-amber-400"
        disabled={status === "sending"}
        onClick={() => void submit()}
      >
        Submit readings
      </Button>
      {message ? (
        <div className="text-sm text-zinc-300" role="status">
          {message}
          {status === "error" && message.includes("step-up") ? (
            <Link href={stepUpLink} className="mt-2 block text-amber-400 underline">
              Verify biometrics to continue
            </Link>
          ) : null}
        </div>
      ) : null}
    </div>
  );
}