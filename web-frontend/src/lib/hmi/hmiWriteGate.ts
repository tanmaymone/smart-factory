import { isRegistryLive } from "@/lib/registryLiveness";
import { writeBlock } from "@/lib/writeNodeGuard";
import type { TelemetryRow } from "@/lib/types";

export function canUseHmiInlineWrite(input: {
  tagCode: string;
  rowByTag: Map<string, TelemetryRow>;
  writesAllowed: boolean;
  siteLifecycle?: "DRAFT" | "VERIFIED" | "ACTIVE" | "ARCHIVED";
  lineLifecycle?: "DRAFT" | "VERIFIED" | "ACTIVE" | "ARCHIVED";
}): boolean {
  if (!input.writesAllowed) return false;
  const row = input.rowByTag.get(input.tagCode);
  if (!row || !row.writable || writeBlock(row)) return false;
  return isRegistryLive({
    siteLifecycle: input.siteLifecycle,
    lineLifecycle: input.lineLifecycle,
    tagLifecycle: row.lifecycle,
  });
}