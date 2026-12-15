"use client";

import { useEffect, useState } from "react";
import { ParameterTrendBucketList } from "@/components/trend/ParameterTrendBucketList";
import { ParameterTrendChart } from "@/components/trend/ParameterTrendChart";
import { ParameterTrendSummary } from "@/components/trend/ParameterTrendSummary";
import { ParameterTrendWindowControls } from "@/components/trend/ParameterTrendWindowControls";
import { fetchReadingSeries } from "@/lib/logbookApi";
import { trendStatsFromReadingSeries } from "@/lib/logbookTrendStats";
import type { EquipmentByQrResponse } from "@/lib/logbookTypes";
import type { TrendIntervalToken, TrendStatsPayload } from "@/lib/trendInterval";
import {
  datetimeLocalToIso,
  defaultTrendFromIso,
  defaultTrendToIso,
  isoToDatetimeLocal,
} from "@/lib/trendWindow";

export function RoundTrendsTab({
  equipment,
  qrToken,
}: {
  equipment: EquipmentByQrResponse;
  qrToken: string;
}) {
  const numericParams = equipment.parameters.filter((p) => p.active);
  const [parameterId, setParameterId] = useState(numericParams[0]?.id ?? "");
  const [stats, setStats] = useState<TrendStatsPayload | null>(null);
  const [status, setStatus] = useState<"idle" | "loading" | "ok" | "error">("idle");
  const [fromLocal, setFromLocal] = useState(() => isoToDatetimeLocal(defaultTrendFromIso(24 * 7)));
  const [toLocal, setToLocal] = useState(() => isoToDatetimeLocal(defaultTrendToIso()));
  const [interval, setInterval] = useState<TrendIntervalToken>("1h");

  useEffect(() => {
    if (!parameterId) return;
    const from = datetimeLocalToIso(fromLocal);
    const to = datetimeLocalToIso(toLocal);
    if (!from || !to || new Date(from).getTime() >= new Date(to).getTime()) {
      setStatus("error");
      setStats(null);
      return;
    }
    const controller = new AbortController();
    setStatus("loading");
    void fetchReadingSeries(
      { qrToken, parameterId, from, to, interval, limit: 500 },
      controller.signal,
    ).then((series) => {
      const payload = trendStatsFromReadingSeries(from, to, series);
      setStats(payload);
      const empty = !payload || payload.sampleCount === 0 || payload.buckets.length < 2;
      setStatus(empty ? "error" : "ok");
    });
    return () => controller.abort();
  }, [parameterId, qrToken, fromLocal, toLocal, interval]);

  const selected = numericParams.find((p) => p.id === parameterId);
  const unit = selected?.unit ?? "";

  return (
    <div className="flex flex-col gap-4">
      <label className="text-sm text-zinc-400">
        Parameter
        <select
          className="mt-1 min-h-12 w-full rounded-sm border border-zinc-700 bg-zinc-900 px-2 text-zinc-100"
          value={parameterId}
          onChange={(e) => setParameterId(e.target.value)}
        >
          {numericParams.map((p) => (
            <option key={p.id} value={p.id}>
              {p.name}
            </option>
          ))}
        </select>
      </label>
      <ParameterTrendWindowControls
        fromLocal={fromLocal}
        toLocal={toLocal}
        interval={interval}
        onFrom={setFromLocal}
        onTo={setToLocal}
        onInterval={setInterval}
      />
      {status === "loading" ? <p className="text-sm text-zinc-400">Loading trend…</p> : null}
      {status === "error" ? (
        <p className="text-sm text-zinc-400">Not enough numeric points for a trend.</p>
      ) : null}
      {status === "ok" && stats ? (
        <>
          <ParameterTrendSummary stats={stats} unit={unit} />
          <div className="rounded-sm border border-zinc-700 bg-zinc-950/60 p-3">
            <ParameterTrendChart buckets={stats.buckets} />
          </div>
          {selected ? (
            <p className="text-xs text-zinc-500">
              Range hint: {selected.minValue ?? "—"} – {selected.maxValue ?? "—"} {unit}
            </p>
          ) : null}
          <ParameterTrendBucketList buckets={stats.buckets} unit={unit} />
        </>
      ) : null}
    </div>
  );
}