import { isRegistryLive } from "@/lib/registryLiveness";
import type {
  EdgeHealthState,
  LatestTagState,
  RegistryLifecycle,
  TagMapping,
} from "@/lib/types";

export type MvFreshness = "LIVE" | "STALE" | "NO DATA" | "NOT ACTIVE";
export type MvWritability = "WRITABLE" | "READ-ONLY";

export function resolveMvFreshness(
  tag: TagMapping | undefined,
  sample: LatestTagState | undefined,
  siteLifecycle: RegistryLifecycle | null | undefined,
  lineLifecycle: RegistryLifecycle | null | undefined,
  edgeHealth: EdgeHealthState | null | undefined,
): { freshness: MvFreshness; title?: string } {
  if (
    !tag ||
    !isRegistryLive({
      siteLifecycle,
      lineLifecycle,
      tagLifecycle: tag.lifecycle,
    })
  ) {
    return { freshness: "NOT ACTIVE" };
  }
  if (!sample) {
    return { freshness: "NO DATA" };
  }
  if (edgeHealth?.status === "OFFLINE") {
    const age =
      sample.ageMs != null ? ` · age ${Math.round(sample.ageMs / 1000)}s` : "";
    return { freshness: "STALE", title: `EDGE_OFFLINE${age}` };
  }
  if (sample.stale) {
    const parts = [sample.staleReason ?? "stale"];
    if (sample.ageMs != null) {
      parts.push(`${Math.round(sample.ageMs / 1000)}s`);
    }
    return { freshness: "STALE", title: parts.join(" · ") };
  }
  return { freshness: "LIVE" };
}

export function resolveMvWritability(
  tag: TagMapping | undefined,
  sample: LatestTagState | undefined,
): MvWritability {
  if (!tag?.writable) {
    return "READ-ONLY";
  }
  if (sample?.nodeWritable === false) {
    return "READ-ONLY";
  }
  return "WRITABLE";
}