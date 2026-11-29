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