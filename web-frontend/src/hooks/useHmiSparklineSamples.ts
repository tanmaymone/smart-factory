"use client";

import { useEffect, useRef, useState } from "react";
import { numericSampleValue } from "@/lib/hmiAst";
import {
  appendSparklineSample,
  sampleTimeFromTelemetryRow,
  sparklineTagWindows,
} from "@/lib/hmi/sparklineSamples";
import type { HmiElement } from "@/lib/hmiTypes";
import {
  fetchTelemetryHistory,
  type SparklineSample,
  sparklineSamplesFromHistory,
} from "@/lib/telemetryHistoryApi";
import type { TelemetryRow } from "@/lib/types";

export function useHmiSparklineSamples(input: {
  siteId: string;
  lineId: string;
  elements: HmiElement[] | null | undefined;
  rows: TelemetryRow[];
}): Map<string, SparklineSample[]> {
  const [samplesByTag, setSamplesByTag] = useState<Map<string, SparklineSample[]>>(
    () => new Map(),
  );
  const lastLiveSampleRef = useRef<Map<string, SparklineSample>>(new Map());
  const historyGenRef = useRef(0);

  const elementsKey =
    input.elements?.map((el) => (el.type === "MINI_SPARKLINE" ? `${el.id}:${el.tagCode}:${el.windowSec}` : "")).join("|") ?? "";

  useEffect(() => {
    setSamplesByTag(new Map());
    lastLiveSampleRef.current = new Map();
  }, [input.siteId, input.lineId]);

  useEffect(() => {
    if (!input.elements?.length) return;
    const tagWindows = sparklineTagWindows(input.elements);
    if (tagWindows.size === 0) return;

    const gen = ++historyGenRef.current;
    const controller = new AbortController();

    void (async () => {
      const seeded = new Map<string, SparklineSample[]>();
      const lastLive = new Map<string, SparklineSample>();

      await Promise.all(
        [...tagWindows.entries()].map(async ([tagCode, windowSec]) => {
          const from = new Date(Date.now() - windowSec * 1000).toISOString();
          const result = await fetchTelemetryHistory(
            {
              siteId: input.siteId,
              lineId: input.lineId,
              tagCode,
              from,
              limit: 500,
            },
            controller.signal,
          );
          if (!result.ok || gen !== historyGenRef.current) return;
          const history = sparklineSamplesFromHistory(result.points);
          if (history.length > 0) {
            seeded.set(tagCode, history);
            lastLive.set(tagCode, history[history.length - 1]!);
          }
        }),
      );

      if (gen !== historyGenRef.current || controller.signal.aborted) return;
      lastLiveSampleRef.current = lastLive;
      setSamplesByTag(seeded);
    })();

    return () => controller.abort();
  }, [input.siteId, input.lineId, elementsKey]);

  useEffect(() => {
    if (!input.elements?.length) return;
    const tagCodes = new Set(sparklineTagWindows(input.elements).keys());
    if (tagCodes.size === 0) return;

    setSamplesByTag((prev) => {
      let next: Map<string, SparklineSample[]> | null = null;
      const read = () => next ?? prev;
      const write = (tagCode: string, list: SparklineSample[]) => {
        if (!next) next = new Map(prev);
        next.set(tagCode, list);
      };

      for (const row of input.rows) {
        if (!tagCodes.has(row.tagCode)) continue;
        const value = numericSampleValue(row.value);
        if (value == null) continue;
        const sample: SparklineSample = {
          t: sampleTimeFromTelemetryRow(row),
          v: value,
        };
        const last = lastLiveSampleRef.current.get(row.tagCode);
        if (last && last.t === sample.t && last.v === sample.v) continue;
        lastLiveSampleRef.current.set(row.tagCode, sample);
        write(row.tagCode, appendSparklineSample(read().get(row.tagCode) ?? [], sample));
      }

      return next ?? prev;
    });
  }, [input.rows, input.elements]);

  return samplesByTag;
}