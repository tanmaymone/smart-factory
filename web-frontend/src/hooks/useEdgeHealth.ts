"use client";

import { useEffect, useState } from "react";
import {
  mergeEdgeHealth,
  parseEdgeHealthState,
  pickEdgeHealthForSite,
} from "@/lib/edgeHealth";
import type { EdgeHealthState } from "@/lib/types";

const POLL_MS = 10_000;

async function fetchEdgeStatus(
  siteId: string,
  signal: AbortSignal,
): Promise<EdgeHealthState | null> {
  const params = new URLSearchParams({ siteId });
  const response = await fetch(`/api/telemetry/edge-status?${params}`, {
    signal,
    cache: "no-store",
    credentials: "same-origin",
  });
  if (!response.ok) {
    throw new Error(`HTTP ${response.status}`);
  }
  const payload = (await response.json()) as unknown;
  if (!Array.isArray(payload)) {
    return null;
  }
  const rows = payload
    .map((item) => parseEdgeHealthState(item))
    .filter((item): item is EdgeHealthState => item != null);
  return pickEdgeHealthForSite(rows, siteId);
}

export function useEdgeHealth(
  siteId: string,
  liveEdgeHealth: EdgeHealthState | null,
): EdgeHealthState | null {
  const [restHealth, setRestHealth] = useState<EdgeHealthState | null>(null);

  useEffect(() => {
    if (!siteId) {
      setRestHealth(null);
      return;
    }
    const controller = new AbortController();
    let poll: ReturnType<typeof setInterval> | null = null;

    const load = async () => {
      try {
        const next = await fetchEdgeStatus(siteId, controller.signal);
        if (!controller.signal.aborted) {
          setRestHealth(next);
        }
      } catch (error) {
        if (controller.signal.aborted) {
          return;
        }
        console.warn("edge-status fetch failed", error);
      }
    };

    void load();
    poll = setInterval(() => void load(), POLL_MS);

    return () => {
      controller.abort();
      if (poll != null) {
        clearInterval(poll);
      }
    };
  }, [siteId]);

  return mergeEdgeHealth(restHealth, liveEdgeHealth);
}