"use client";

import { useEffect, useRef, useState } from "react";
import { formatRelativeAgeMs, formatTimestamp, resolveAgeMs } from "@/lib/format";

export function TagAgeCell({
  timestamp,
  ageMs,
}: {
  timestamp: string | null;
  ageMs?: number | null;
}) {
  const [tick, setTick] = useState(0);
  const anchorMs = useRef<number>(Date.now());
  const anchorAge = useRef<number | null>(ageMs ?? null);

  useEffect(() => {
    anchorMs.current = Date.now();
    anchorAge.current = ageMs ?? null;
  }, [timestamp, ageMs]);

  useEffect(() => {
    const id = setInterval(() => setTick((value) => value + 1), 1000);
    return () => clearInterval(id);
  }, []);

  void tick;
  const now = Date.now();
  const baseAge =
    anchorAge.current != null
      ? anchorAge.current + Math.max(0, now - anchorMs.current)
      : resolveAgeMs(timestamp, null, now);
  const relative = formatRelativeAgeMs(baseAge);

  return (
    <div className="flex flex-col gap-0.5">
      <span className="mono font-mono tabular-nums text-slate-300">
        {formatTimestamp(timestamp)}
      </span>
      {relative ? (
        <span className="mono font-mono text-xs tabular-nums text-amber-400/90">
          {relative}
        </span>
      ) : null}
    </div>
  );
}