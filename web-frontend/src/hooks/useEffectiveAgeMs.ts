"use client";

import { useEffect, useState } from "react";
import { resolveAgeMs } from "@/lib/format";

/** Ticks sample age forward without calling impure APIs during render. */
export function useEffectiveAgeMs(
  timestamp: string | null | undefined,
  ageMs: number | null | undefined,
): number | null {
  const [effectiveAgeMs, setEffectiveAgeMs] = useState<number | null>(null);

  useEffect(() => {
    const anchorWall = Date.now();

    const update = () => {
      const now = Date.now();
      const next =
        ageMs != null
          ? ageMs + Math.max(0, now - anchorWall)
          : resolveAgeMs(timestamp ?? null, null, now);
      setEffectiveAgeMs(next);
    };

    update();
    const id = setInterval(update, 1000);
    return () => clearInterval(id);
  }, [timestamp, ageMs]);

  return effectiveAgeMs;
}