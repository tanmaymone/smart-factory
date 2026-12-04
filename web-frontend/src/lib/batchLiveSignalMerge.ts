import type { BatchStreamSignalSummary } from "@/lib/batchStreamTypes";
import type { TagLiveSignalDto } from "@/lib/recipeTypes";

export function mergeSignalSummaryOntoTag(
  base: TagLiveSignalDto,
  summary: BatchStreamSignalSummary,
  capturedAt: string,
): TagLiveSignalDto {
  const replay = summary.status === "REPLAY";
  return {
    ...base,
    status: summary.status,
    filteredValue: summary.filteredValue,
    d1Value: summary.d1Value,
    d2Value: summary.d2Value,
    r2: summary.r2,
    sampleCount: summary.sampleCount,
    windowSec: summary.windowSec,
    valid: summary.valid,
    resetReason: summary.resetReason,
    lastSampleAt: capturedAt,
    replayCount: replay ? base.replayCount + 1 : base.replayCount,
    lastReplayAt: replay ? capturedAt : base.lastReplayAt,
  };
}

export function mergeSignalUpdates(
  signals: TagLiveSignalDto[],
  updates: BatchStreamSignalSummary[],
  capturedAt: string,
): TagLiveSignalDto[] {
  if (!updates.length) return signals;
  const byCode = new Map(signals.map((s) => [s.tagCode, s]));
  for (const summary of updates) {
    const existing = byCode.get(summary.tagCode);
    if (!existing) continue;
    byCode.set(
      summary.tagCode,
      mergeSignalSummaryOntoTag(existing, summary, capturedAt),
    );
  }
  return signals.map((s) => byCode.get(s.tagCode) ?? s);
}