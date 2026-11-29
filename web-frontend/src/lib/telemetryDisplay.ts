import { resolveAgeMs } from "@/lib/format";
import { isRegistryLive } from "@/lib/registryLiveness";
import type { EdgeHealthState, Quality, RegistryLifecycle, StaleReason } from "@/lib/types";

export type FeedState =
  | "pendingActivation"
  | "idle"
  | "noDataYet"
  | "live"
  | "stale"
  | "edgeOffline"
  | "uncertain"
  | "bad";

const DEFAULT_TAG_STALE_MS_RAW =
  typeof process !== "undefined"
    ? process.env.NEXT_PUBLIC_TAG_STALE_MS
    : undefined;

export const DEFAULT_TAG_STALE_MS =
  DEFAULT_TAG_STALE_MS_RAW != null && DEFAULT_TAG_STALE_MS_RAW !== ""
    ? Number(DEFAULT_TAG_STALE_MS_RAW)
    : 60_000;

export type BadgeVariant = "slate" | "emerald" | "amber" | "rose";

export function resolveEffectiveAgeMs(
  timestamp: string | null | undefined,
  ageMs: number | null | undefined,
  nowMs: number = Date.now(),
): number | null {
  return resolveAgeMs(timestamp, ageMs, nowMs);
}

export function deriveTelemetryFeedState(input: {
  siteLifecycle?: RegistryLifecycle | null;
  lineLifecycle?: RegistryLifecycle | null;
  tagLifecycle?: RegistryLifecycle | null;
  hasSample: boolean;
  quality?: Quality | null;
  stale?: boolean;
  staleReason?: StaleReason | null;
  edgeHealth?: EdgeHealthState | null;
}): FeedState {
  if (
    !isRegistryLive({
      siteLifecycle: input.siteLifecycle,
      lineLifecycle: input.lineLifecycle,
      tagLifecycle: input.tagLifecycle,
    })
  ) {
    return "pendingActivation";
  }
  if (input.edgeHealth?.status === "IDLE") {
    return "idle";
  }
  if (input.stale) {
    if (
      input.staleReason === "EDGE_OFFLINE" ||
      input.edgeHealth?.status === "OFFLINE"
    ) {
      return "edgeOffline";
    }
    return "stale";
  }
  if (!input.hasSample) {
    return "noDataYet";
  }
  if (input.quality === "GOOD") {
    return "live";
  }
  if (input.quality === "UNCERTAIN") {
    return "uncertain";
  }
  if (input.quality === "BAD") {
    return "bad";
  }
  return "noDataYet";
}

export function feedStateLabel(state: FeedState): string {
  if (state === "pendingActivation") return "Pending Activation";
  if (state === "idle") return "Idle";
  if (state === "noDataYet") return "No Data Yet";
  if (state === "live") return "Live";
  if (state === "stale") return "Stale";
  if (state === "edgeOffline") return "Edge Offline";
  if (state === "uncertain") return "UNCERTAIN";
  return "BAD";
}

export function isSampleFresh(input: {
  siteLifecycle?: RegistryLifecycle | null;
  lineLifecycle?: RegistryLifecycle | null;
  tagLifecycle?: RegistryLifecycle | null;
  hasSample: boolean;
  stale?: boolean;
  timestamp?: string | null;
  ageMs?: number | null;
  edgeHealth?: EdgeHealthState | null;
  nowMs?: number;
  tagStaleMs?: number;
}): boolean {
  if (
    !isRegistryLive({
      siteLifecycle: input.siteLifecycle,
      lineLifecycle: input.lineLifecycle,
      tagLifecycle: input.tagLifecycle,
    })
  ) {
    return false;
  }
  if (input.edgeHealth?.status === "IDLE") {
    return false;
  }
  if (!input.hasSample) {
    return false;
  }
  if (input.stale) {
    return false;
  }
  const threshold =
    input.tagStaleMs != null && Number.isFinite(input.tagStaleMs)
      ? input.tagStaleMs
      : DEFAULT_TAG_STALE_MS;
  const effectiveAge = resolveEffectiveAgeMs(
    input.timestamp ?? null,
    input.ageMs ?? null,
    input.nowMs ?? Date.now(),
  );
  if (effectiveAge == null) {
    return false;
  }
  return effectiveAge <= threshold;
}

export function opcQualityVariant(quality: Quality | null | undefined): BadgeVariant {
  if (quality === "GOOD") return "emerald";
  if (quality === "UNCERTAIN") return "amber";
  if (quality === "BAD") return "rose";
  return "slate";
}

export function opcQualityLabel(quality: Quality | null | undefined): string {
  if (quality == null || quality === "") {
    return "—";
  }
  return String(quality);
}

export function freshnessChip(input: {
  feedState: FeedState;
  quality?: Quality | null;
  isFresh: boolean;
  relativeAge?: string;
}): { label: string; variant: BadgeVariant } {
  const { feedState, quality, isFresh, relativeAge } = input;
  if (feedState === "pendingActivation") {
    return { label: "Pending Activation", variant: "slate" };
  }
  if (feedState === "idle") {
    return { label: "Idle", variant: "slate" };
  }
  if (feedState === "noDataYet") {
    return { label: "No Data Yet", variant: "slate" };
  }
  if (feedState === "edgeOffline") {
    return {
      label: relativeAge ? `Edge Offline · ${relativeAge}` : "Edge Offline",
      variant: "rose",
    };
  }
  if (feedState === "stale" || !isFresh) {
    const suffix = relativeAge ? ` · ${relativeAge}` : "";
    return { label: `Stale${suffix}`, variant: "amber" };
  }
  if (isFresh && quality === "GOOD") {
    return { label: "Live", variant: "emerald" };
  }
  if (feedState === "uncertain") {
    return {
      label: relativeAge ? `Fresh · ${relativeAge}` : "Fresh",
      variant: "amber",
    };
  }
  if (feedState === "bad") {
    return {
      label: relativeAge ? `Fresh · ${relativeAge}` : "Fresh",
      variant: "rose",
    };
  }
  return { label: "Live", variant: "emerald" };
}