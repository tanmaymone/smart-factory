import {
  resolveEntityLabels,
  scopeMustBeActiveForCommands,
  tagNotOnScopeMessage,
  type ResolvedEntityLabels,
} from "@/lib/entityLabels";
import { isRegistryLive } from "@/lib/registryLiveness";
import { mergeRows } from "@/lib/telemetryState";
import type { LatestTagState, RegistryLifecycle, TagMapping, TelemetryRow } from "@/lib/types";

export type WriteHandoffBlockReason =
  | "SCOPE_NOT_ACTIVE"
  | "TAG_NOT_FOUND"
  | "TAG_NOT_ACTIVE"
  | "TAG_NOT_WRITABLE";

export function resolveWriteHandoffRow(input: {
  tagCode: string;
  registry: TagMapping[];
  liveSamples: Record<string, LatestTagState>;
  siteLifecycle?: RegistryLifecycle | null;
  lineLifecycle?: RegistryLifecycle | null;
}): { row: TelemetryRow | null; blockReason: WriteHandoffBlockReason | null } {
  const scopeActive =
    input.siteLifecycle === "ACTIVE" && input.lineLifecycle === "ACTIVE";
  if (!scopeActive) {
    return { row: null, blockReason: "SCOPE_NOT_ACTIVE" };
  }
  const tag = input.registry.find((t) => t.tagCode === input.tagCode);
  if (!tag) {
    return { row: null, blockReason: "TAG_NOT_FOUND" };
  }
  if (
    !isRegistryLive({
      siteLifecycle: input.siteLifecycle,
      lineLifecycle: input.lineLifecycle,
      tagLifecycle: tag.lifecycle,
    })
  ) {
    return { row: null, blockReason: "TAG_NOT_ACTIVE" };
  }
  if (!tag.writable) {
    return { row: null, blockReason: "TAG_NOT_WRITABLE" };
  }
  const rows = mergeRows([tag], input.liveSamples);
  return { row: rows[0] ?? null, blockReason: null };
}

export function writeHandoffBlockMessage(
  reason: WriteHandoffBlockReason,
  labels: ResolvedEntityLabels = resolveEntityLabels(null),
): string {
  switch (reason) {
    case "SCOPE_NOT_ACTIVE":
      return scopeMustBeActiveForCommands(labels);
    case "TAG_NOT_FOUND":
      return tagNotOnScopeMessage(labels);
    case "TAG_NOT_ACTIVE":
      return "Tag lifecycle must be ACTIVE.";
    case "TAG_NOT_WRITABLE":
      return "Tag is not writable.";
    default:
      return "Command handoff blocked.";
  }
}