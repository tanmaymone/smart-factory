"use client";

import { Badge } from "@/components/ui/badge";
import { formatRelativeAgeMs } from "@/lib/format";
import { useEffectiveAgeMs } from "@/hooks/useEffectiveAgeMs";
import {
  deriveTelemetryFeedState,
  freshnessChip,
  isSampleFresh,
  opcQualityLabel,
  opcQualityVariant,
} from "@/lib/telemetryDisplay";
import type { EdgeHealthState, RegistryLifecycle, TelemetryRow } from "@/lib/types";

export function TelemetryQualityBadge({
  row,
  siteLifecycle,
  lineLifecycle,
  edgeHealth,
}: {
  row: TelemetryRow;
  siteLifecycle?: RegistryLifecycle;
  lineLifecycle?: RegistryLifecycle;
  edgeHealth?: EdgeHealthState | null;
}) {
  const effectiveAgeMs = useEffectiveAgeMs(row.timestamp, row.ageMs);
  const relativeAge = formatRelativeAgeMs(effectiveAgeMs);

  const feedState = deriveTelemetryFeedState({
    siteLifecycle,
    lineLifecycle,
    tagLifecycle: row.lifecycle,
    hasSample: row.hasSample,
    quality: row.quality,
    stale: row.stale,
    staleReason: row.staleReason,
    edgeHealth,
  });

  const fresh = isSampleFresh({
    siteLifecycle,
    lineLifecycle,
    tagLifecycle: row.lifecycle,
    hasSample: row.hasSample,
    stale: row.stale,
    timestamp: row.timestamp,
    ageMs: effectiveAgeMs,
    edgeHealth,
  });

  const opcVariant = opcQualityVariant(row.quality);
  const freshness = freshnessChip({
    feedState,
    quality: row.quality,
    isFresh: fresh,
    relativeAge: relativeAge || undefined,
  });

  return (
    <div className="flex flex-col gap-0.5">
      {row.hasSample ? (
        <Badge variant={opcVariant} className="font-mono text-compact uppercase tracking-wide">
          {opcQualityLabel(row.quality)}
        </Badge>
      ) : (
        <Badge variant="slate">—</Badge>
      )}
      <Badge variant={freshness.variant} className="text-compact">
        {freshness.label}
      </Badge>
    </div>
  );
}