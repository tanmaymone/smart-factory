"use client";

import { useEffect, useMemo, useRef, useState } from "react";
import {
  bandFromEnvelope,
  computeChartScale,
  mergeSignalRingBuffer,
  metricUsesTelemetryHistory,
  polylinePoints,
  ruleMarkersFromLogs,
  type ChartMetric,
  type ChartPoint,
} from "@/lib/batchEnvelopeChart";
import { matchesBatchEventScope } from "@/lib/batchEventScope";
import type { BatchStreamEvent } from "@/lib/batchStreamTypes";
import { listGoldenProfiles, fetchBatchDrift } from "@/lib/batchAiApi";
import { listBatchRuleExecutions } from "@/lib/recipeApi";
import { fetchTelemetryHistory } from "@/lib/telemetryHistoryApi";
import type { BatchDriftSnapshotResponse, MetricDriftDto } from "@/lib/batchAiTypes";
import type { QuantileBandDto } from "@/lib/batchAiTypes";
import type { RecipeRuleExecutionLogResponse } from "@/lib/recipeTypes";
import { subscribeTelemetryStream } from "@/lib/telemetryStreamHub";

export function GoldenEnvelopeChart({
  siteId,
  lineId,
  batchId,
  recipeVersionId,
  generation,
}: {
  siteId: string;
  lineId: string;
  batchId: string;
  recipeVersionId: string;
  generation: number;
}) {
  const [metric, setMetric] = useState<ChartMetric>("VALUE");
  const [tagCode, setTagCode] = useState("");
  const [drift, setDrift] = useState<BatchDriftSnapshotResponse | null>(null);
  const [driftEmpty, setDriftEmpty] = useState<string | null>(null);
  const [history, setHistory] = useState<ChartPoint[]>([]);
  const [ring, setRing] = useState<ChartPoint[]>([]);
  const [executions, setExecutions] = useState<RecipeRuleExecutionLogResponse[]>([]);
  const ringRef = useRef(ring);
  ringRef.current = ring;

  useEffect(() => {
    const controller = new AbortController();
    setDriftEmpty(null);
    void fetchBatchDrift(batchId, controller.signal)
      .then((d) => {
        setDrift(d);
        if (!tagCode && d.tags[0]) setTagCode(d.tags[0].tagCode);
      })
      .catch((e: { code?: string; status?: number }) => {
        setDrift(null);
        if (e.code === "NO_ACTIVE_GOLDEN_PROFILE" || e.status === 404) {
          setDriftEmpty("No active golden profile for this recipe version");
        }
      });
    void listBatchRuleExecutions(batchId, { page: 0, size: 50 }, controller.signal).then(
      (page) => setExecutions(page.items),
    );
    return () => controller.abort();
  }, [batchId, generation]);

  const tags = drift?.tags.map((t) => t.tagCode) ?? [];

  useEffect(() => {
    if (!tagCode || !metricUsesTelemetryHistory(metric)) {
      setHistory([]);
      return;
    }
    const controller = new AbortController();
    void fetchTelemetryHistory(
      { siteId, lineId, tagCode, from: new Date(Date.now() - 6 * 3600_000).toISOString(), limit: 300 },
      controller.signal,
    ).then((res) => {
      if (!res.ok) {
        setHistory([]);
        return;
      }
      setHistory(
        res.points
          .filter((p) => p.numericValue != null)
          .map((p) => ({ tMs: Date.parse(p.time), y: p.numericValue as number })),
      );
    });
    return () => controller.abort();
  }, [siteId, lineId, tagCode, metric, generation]);

  useEffect(() => {
    return subscribeTelemetryStream({
      onBatchEvent: (event: BatchStreamEvent) => {
        if (!matchesBatchEventScope(event, siteId, lineId, batchId)) return;
        if (event.eventType !== "SIGNAL_UPDATE" || metric === "VALUE") return;
        const updates: ChartPoint[] = [];
        const tMs = Date.parse(event.capturedAt);
        for (const s of event.signals) {
          if (s.tagCode !== tagCode) continue;
          const y = metric === "D1" ? s.d1Value : s.d2Value;
          if (y != null) updates.push({ tMs, y });
        }
        if (updates.length) {
          setRing((prev) => mergeSignalRingBuffer(prev, updates));
        }
      },
      onTag: (data) => {
        if (metric !== "VALUE") return;
        try {
          const sample = JSON.parse(data) as { tagCode?: string; numericValue?: number; timestamp?: string; siteId?: string; lineId?: string };
          if (sample.siteId !== siteId || sample.lineId !== lineId || sample.tagCode !== tagCode) return;
          if (sample.numericValue == null || !sample.timestamp) return;
          setHistory((prev) =>
            mergeSignalRingBuffer(prev, [
              { tMs: Date.parse(sample.timestamp!), y: sample.numericValue! },
            ]),
          );
        } catch {
          // ignore
        }
      },
    });
  }, [siteId, lineId, batchId, tagCode, metric]);

  const tagDrift = drift?.tags.find((t) => t.tagCode === tagCode);
  const band = useMemo(() => {
    if (!tagDrift) return { p10: null, p50: null, p90: null };
    const m = metric === "VALUE" ? tagDrift.value : metric === "D1" ? tagDrift.d1 : tagDrift.d2;
    return bandFromEnvelope(metricDriftToBand(m));
  }, [tagDrift, metric]);

  const livePoints = metric === "VALUE" ? history : ring;
  const scale = computeChartScale(livePoints, [band], 400, 160);
  const markers = ruleMarkersFromLogs(executions);

  return (
    <section className="rounded-lg border border-border bg-card p-4" data-testid="golden-envelope-chart">
      <div className="flex flex-wrap items-center gap-2">
        <h3 className="text-sm font-medium">Golden envelope</h3>
        <select
          className="rounded border border-border bg-background px-2 py-1 text-sm"
          value={tagCode}
          onChange={(e) => setTagCode(e.target.value)}
        >
          {tags.map((t) => (
            <option key={t} value={t}>
              {t}
            </option>
          ))}
        </select>
        {(["VALUE", "D1", "D2"] as ChartMetric[]).map((m) => (
          <button
            key={m}
            type="button"
            className={`rounded border px-2 py-1 text-compact ${metric === m ? "border-border-emphasis bg-primary text-primary-foreground" : "border-border"}`}
            onClick={() => setMetric(m)}
          >
            {m}
          </button>
        ))}
      </div>
      {driftEmpty ? <p className="mt-2 text-sm text-muted-foreground">{driftEmpty}</p> : null}
      {tagDrift ? (
        <p className="mt-1 text-compact text-cyan-400">
          z=
          {(metric === "VALUE"
            ? tagDrift.value?.zScore
            : metric === "D1"
              ? tagDrift.d1?.zScore
              : tagDrift.d2?.zScore) ?? "—"}{" "}
          reliable={String(drift?.driftReliable)}
        </p>
      ) : null}
      <svg viewBox="0 0 400 160" className="mt-2 w-full text-cyan-400" role="img">
        {band.p10 != null && band.p90 != null ? (
          <rect
            x={8}
            y={scale.height}
            width={scale.width}
            height={8}
            className="fill-cyan-500/20"
            data-testid="envelope-band"
          />
        ) : null}
        {band.p50 != null ? (
          <line x1={8} x2={8 + scale.width} y1={80} y2={80} strokeDasharray="4 2" stroke="currentColor" />
        ) : null}
        {livePoints.length > 1 ? (
          <polyline
            fill="none"
            stroke="currentColor"
            strokeWidth="1.5"
            points={polylinePoints(livePoints, scale)}
            data-testid={metric === "VALUE" ? "value-trace" : "derivative-trace"}
          />
        ) : null}
        {markers.map((m, i) => (
          <circle key={i} cx={8 + (i % 20) * 12} cy={24} r={3} className="fill-amber-400" />
        ))}
      </svg>
      {metric !== "VALUE" ? (
        <p className="text-compact text-muted-foreground">Live-session derivative trace (no telemetry_history).</p>
      ) : null}
    </section>
  );
}

function metricDriftToBand(drift: MetricDriftDto | null): QuantileBandDto | null {
  if (!drift) return null;
  return {
    sampleCount: 0,
    p10: drift.p10,
    p50: drift.p50,
    p90: drift.p90,
    mean: null,
    stdDev: null,
  };
}