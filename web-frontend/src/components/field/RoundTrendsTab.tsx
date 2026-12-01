"use client";

import { useEffect, useMemo, useState } from "react";
import { fetchReadingSeries } from "@/lib/logbookApi";
import type { EquipmentByQrResponse } from "@/lib/logbookTypes";

export function RoundTrendsTab({
  equipment,
  qrToken,
}: {
  equipment: EquipmentByQrResponse;
  qrToken: string;
}) {
  const numericParams = equipment.parameters.filter((p) => p.active);
  const [parameterId, setParameterId] = useState(numericParams[0]?.id ?? "");
  const [points, setPoints] = useState<{ x: number; y: number; t: string }[]>([]);

  useEffect(() => {
    if (!parameterId) return;
    const controller = new AbortController();
    void fetchReadingSeries({ qrToken, parameterId, limit: 500 }, controller.signal).then((series) => {
      const mapped = series.points.map((p, index) => ({
        x: index,
        y: p.valueNumeric,
        t: p.recordedAt,
      }));
      setPoints(mapped);
    });
    return () => controller.abort();
  }, [parameterId, qrToken]);

  const path = useMemo(() => {
    if (points.length < 2) return null;
    const ys = points.map((p) => p.y);
    const min = Math.min(...ys);
    const max = Math.max(...ys);
    const span = max - min || 1;
    const w = 280;
    const h = 80;
    const step = w / (points.length - 1);
    const coords = points.map((p, i) => {
      const x = i * step;
      const y = h - ((p.y - min) / span) * (h - 4) - 2;
      return `${x},${y}`;
    });
    return { points: coords.join(" "), w, h, min, max };
  }, [points]);

  const selected = numericParams.find((p) => p.id === parameterId);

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
      {path ? (
        <svg viewBox={`0 0 ${path.w} ${path.h}`} className="w-full text-cyan-400" role="img">
          <polyline fill="none" stroke="currentColor" strokeWidth="1.5" points={path.points} />
        </svg>
      ) : (
        <p className="text-sm text-zinc-400">Not enough numeric points for a trend.</p>
      )}
      {selected ? (
        <p className="text-xs text-zinc-500">
          Range hint: {selected.minValue ?? "—"} – {selected.maxValue ?? "—"} {selected.unit ?? ""}
        </p>
      ) : null}
    </div>
  );
}