import type { BatchStreamEvent } from "@/lib/batchStreamTypes";

export function matchesBatchEventScope(
  event: BatchStreamEvent,
  siteId: string,
  lineId: string,
  batchRunId: string,
): boolean {
  return (
    event.siteId === siteId &&
    event.lineId === lineId &&
    event.batchRunId === batchRunId
  );
}