"use client";

import { StatusLedBadge } from "@/components/ui/status-led-badge";
import { resolveMvFreshness, resolveMvWritability } from "@/lib/mvTagStatus";
import type {
  EdgeHealthState,
  LatestTagState,
  RegistryLifecycle,
  TagMapping,
} from "@/lib/types";

export function MvStatusPills({
  tagCode,
  registry,
  liveSamples,
  siteLifecycle,
  lineLifecycle,
  edgeHealth,
}: {
  tagCode: string;
  registry: TagMapping[];
  liveSamples: Record<string, LatestTagState>;
  siteLifecycle?: RegistryLifecycle | null;
  lineLifecycle?: RegistryLifecycle | null;
  edgeHealth?: EdgeHealthState | null;
}) {
  const tag = registry.find((t) => t.tagCode === tagCode);
  const sample = liveSamples[tagCode];
  const fresh = resolveMvFreshness(tag, sample, siteLifecycle, lineLifecycle, edgeHealth);
  const write = resolveMvWritability(tag, sample);
  const liveTone = fresh.freshness === "LIVE" ? "good" : fresh.freshness === "STALE" ? "warn" : "idle";

  return (
    <span className="inline-flex flex-wrap gap-1" data-testid={`mv-pills-${tagCode}`}>
      <StatusLedBadge tone={liveTone} title={fresh.title}>
        {fresh.freshness}
      </StatusLedBadge>
      <span className="rounded border border-border px-1 text-compact text-muted-foreground">
        {write}
      </span>
    </span>
  );
}