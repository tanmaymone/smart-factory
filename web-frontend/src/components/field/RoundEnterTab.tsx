"use client";

import { useCallback, useMemo, useState } from "react";
import Link from "next/link";
import { CommandButtonWithInfo } from "@/components/help/CommandButtonWithInfo";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { RoundLinkedTelemetryHint } from "@/components/field/RoundLinkedTelemetryHint";
import { RoundReadingEvidenceField } from "@/components/field/RoundReadingEvidenceField";
import { useRoundEvidence } from "@/components/field/useRoundEvidence";
import type { EquipmentByQrResponse, LinkedTelemetryView, ReadingEntryInput } from "@/lib/logbookTypes";
import { fetchLatestTelemetryForScope, submitRoundReadingsMultipart } from "@/lib/logbookApi";
import type { LatestTagState } from "@/lib/types";
import { RoundAdhocEntries, type AdhocRow } from "@/components/field/RoundAdhocEntries";
import { evaluateRangeHint, filterBlankEntries } from "@/lib/roundQrGrant";

export function RoundEnterTab({
  equipment,
  qrToken,
}: {
  equipment: EquipmentByQrResponse;
  qrToken: string;
}) {
  const [values, setValues] = useState<Record<string, string>>({});
  const [submissionId] = useState(() => crypto.randomUUID());
  const [status, setStatus] = useState<"idle" | "sending" | "ok" | "error">("idle");
  const [message, setMessage] = useState<string | null>(null);
  const [liveOverrides, setLiveOverrides] = useState<Record<string, LinkedTelemetryView>>({});
  const [refreshing, setRefreshing] = useState(false);
  const [adhocRows, setAdhocRows] = useState<AdhocRow[]>([]);
  const evidence = useRoundEvidence();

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

  const rowKeysToSubmit = useMemo(() => {
    const keys: string[] = [];
    for (const e of entries) {
      if (e.valueText.trim()) keys.push(e.parameterId);
    }
    for (const r of adhocRows) {
      if (r.adhocName.trim() && r.valueText.trim()) keys.push(r.clientKey);
    }
    return keys;
  }, [entries, adhocRows]);

  const canSubmit =
    rowKeysToSubmit.length > 0 &&
    rowKeysToSubmit.every((k) => evidence.rowRef[k] && evidence.byRef[evidence.rowRef[k] ?? ""]);

  const submit = async () => {
    const catalogEntries: ReadingEntryInput[] = filterBlankEntries(
      entries
        .filter((e) => e.valueText.trim())
        .map((e) => ({
          parameterId: e.parameterId,
          valueText: e.valueText.trim(),
          evidenceRef: evidence.rowRef[e.parameterId]!,
        })),
    );
    const adhoc: ReadingEntryInput[] = adhocRows
      .filter((r) => r.adhocName.trim() && r.valueText.trim())
      .map((r) => ({
        adhocName: r.adhocName.trim(),
        adhocUnit: r.adhocUnit.trim() === "" ? undefined : r.adhocUnit.trim(),
        valueText: r.valueText.trim(),
        evidenceRef: evidence.rowRef[r.clientKey]!,
      }));
    const nonBlank: ReadingEntryInput[] = [...catalogEntries, ...adhoc];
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
    const refs = new Set(nonBlank.map((e) => e.evidenceRef));
    const result = await submitRoundReadingsMultipart(
      JSON.stringify(payload),
      evidence.filesForRefs(refs),
      submissionId,
    );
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
    setMessage("Readings saved. Photo check running.");
    setValues({});
    setAdhocRows([]);
    evidence.resetAll();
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
        const rowKey = row.param.id;
        const ref = evidence.rowRef[rowKey];
        const hint = evaluateRangeHint(row.valueText, row.param.minValue, row.param.maxValue);
        const linked = resolveLive(row.param.id, row.param.liveTelemetry);
        const preview = ref ? evidence.byRef[ref]?.previewUrl ?? null : null;
        return (
          <div key={row.param.id} className="flex flex-col gap-2">
            <label className="flex flex-col gap-1.5">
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
                <RoundLinkedTelemetryHint live={linked} unit={row.param.unit} manualValueText={row.valueText} />
              ) : null}
            </label>
            {row.valueText.trim() ? (
              <RoundReadingEvidenceField
                label="Gauge photo"
                previewUrl={preview}
                reuseOptions={evidence.reuseOptions.filter((o) => o.evidenceRef !== ref)}
                onCapture={(file) => void evidence.assignCapture(rowKey, row.param.name, file)}
                onRetake={() => evidence.retake(rowKey)}
                onReuse={(r) => evidence.reuse(rowKey, r)}
                blockedMessage={evidence.blocked[rowKey]}
              />
            ) : null}
          </div>
        );
      })}
      <RoundAdhocEntries rows={adhocRows} onChange={setAdhocRows} />
      {adhocRows
        .filter((r) => r.adhocName.trim() && r.valueText.trim())
        .map((r) => {
          const ref = evidence.rowRef[r.clientKey];
          const preview = ref ? evidence.byRef[ref]?.previewUrl ?? null : null;
          return (
            <RoundReadingEvidenceField
              key={r.clientKey}
              label={`Photo for ${r.adhocName.trim()}`}
              previewUrl={preview}
              reuseOptions={evidence.reuseOptions.filter((o) => o.evidenceRef !== ref)}
              onCapture={(file) => void evidence.assignCapture(r.clientKey, r.adhocName.trim(), file)}
              onRetake={() => evidence.retake(r.clientKey)}
              onReuse={(evidenceRef) => evidence.reuse(r.clientKey, evidenceRef)}
              blockedMessage={evidence.blocked[r.clientKey]}
            />
          );
        })}
      <CommandButtonWithInfo termId="logbook.submit-readings" variant="field">
        <Button
          type="button"
          className="min-h-12 w-full bg-amber-500 text-zinc-950 hover:bg-amber-400"
          disabled={status === "sending" || !canSubmit}
          onClick={() => void submit()}
        >
          Submit readings
        </Button>
      </CommandButtonWithInfo>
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