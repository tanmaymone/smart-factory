"use client";

import { useCallback, useMemo, useRef, useState } from "react";
import Link from "next/link";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { RoundLinkedTelemetryHint } from "@/components/field/RoundLinkedTelemetryHint";
import type { EquipmentByQrResponse, LinkedTelemetryView } from "@/lib/logbookTypes";
import {
  fetchLatestTelemetryForScope,
  submitRoundReadingsJson,
  submitRoundReadingsMultipart,
} from "@/lib/logbookApi";
import type { LatestTagState } from "@/lib/types";
import {
  adhocRowsToEntries,
  RoundAdhocEntries,
  type AdhocRow,
} from "@/components/field/RoundAdhocEntries";
import {
  evaluateRangeHint,
  filterBlankEntries,
} from "@/lib/roundQrGrant";
import type { ReadingEntryInput } from "@/lib/logbookTypes";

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
  const [liveOverrides, setLiveOverrides] = useState<Record<string, LinkedTelemetryView>>({});
  const [refreshing, setRefreshing] = useState(false);
  const [adhocRows, setAdhocRows] = useState<AdhocRow[]>([]);
  const fileRef = useRef<HTMLInputElement>(null);

  const hasLinkedLive = useMemo(
    () => equipment.parameters.some((p) => p.active && (liveOverrides[p.id] ?? p.liveTelemetry) != null),
    [equipment.parameters, liveOverrides],
  );

  const resolveLive = useCallback(
    (parameterId: string, base: LinkedTelemetryView | null | undefined) =>
      liveOverrides[parameterId] ?? base ?? null,
    [liveOverrides],
  );

  const mergeLatest = useCallback(
    (tags: LatestTagState[]) => {
      const byCode = new Map(tags.map((t) => [t.tagCode, t]));
      const next: Record<string, LinkedTelemetryView> = {};
      for (const p of equipment.parameters) {
        const base = p.liveTelemetry;
        if (!p.active || base == null) continue;
        const sample = byCode.get(base.tagCode);
        if (!sample) {
          next[p.id] = {
            ...base,
            liveValue: null,
            liveNumericValue: null,
            liveQuality: base.liveQuality,
            liveTimestamp: null,
            ageMs: null,
            stale: false,
            staleReason: null,
            discrepancyFlag: false,
            discrepancySuppressedReason: "LIVE_UNAVAILABLE",
          };
          continue;
        }
        const numeric =
          typeof sample.value === "number" && Number.isFinite(sample.value) ? sample.value : null;
        next[p.id] = {
          ...base,
          liveValue: sample.value,
          liveNumericValue: numeric,
          liveQuality: sample.quality,
          liveTimestamp: sample.timestamp,
          ageMs: sample.ageMs ?? null,
          stale: sample.stale ?? false,
          staleReason: sample.staleReason ?? null,
          discrepancyFlag: base.discrepancyFlag,
          discrepancySuppressedReason: base.discrepancySuppressedReason,
        };
      }
      setLiveOverrides(next);
    },
    [equipment.parameters],
  );

  const refreshLive = async () => {
    if (!hasLinkedLive) return;
    setRefreshing(true);
    try {
      const tags = await fetchLatestTelemetryForScope(equipment.siteId, equipment.lineId);
      mergeLatest(tags);
    } finally {
      setRefreshing(false);
    }
  };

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
    const catalogEntries: ReadingEntryInput[] = filterBlankEntries(
      entries.map((e) => ({ parameterId: e.parameterId, valueText: e.valueText })),
    );
    const nonBlank: ReadingEntryInput[] = [...catalogEntries, ...adhocRowsToEntries(adhocRows)];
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
    setAdhocRows([]);
    setEvidence(null);
    if (fileRef.current) fileRef.current.value = "";
  };

  const stepUpLink = `/round/sign-in?reason=stepup&next=${encodeURIComponent(`/round/scan/${qrToken}`)}`;

  return (
    <div className="flex flex-col gap-4">
      {hasLinkedLive ? (
        <Button
          type="button"
          size="sm"
          variant="secondary"
          className="self-start"
          disabled={refreshing}
          onClick={() => void refreshLive()}
        >
          Refresh live
        </Button>
      ) : null}
      {entries.map((row) => {
        const hint = evaluateRangeHint(row.valueText, row.param.minValue, row.param.maxValue);
        const linked = resolveLive(row.param.id, row.param.liveTelemetry);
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
            {linked ? (
              <RoundLinkedTelemetryHint
                live={linked}
                unit={row.param.unit}
                manualValueText={row.valueText}
              />
            ) : null}
          </label>
        );
      })}
      <RoundAdhocEntries rows={adhocRows} onChange={setAdhocRows} />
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