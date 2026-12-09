/** Shared promote ladder UI rules (SF-M69). */
export function isPromoteButtonEnabled(
  rule: { id: string; priorApprovedWriteAvailable: boolean },
  backtestReadyRuleId: string | null,
): boolean {
  return rule.priorApprovedWriteAvailable || backtestReadyRuleId === rule.id;
}

export function promoteDialogCanSubmit(
  backtestBatchRunId: string | null,
  priorApprovedWriteAvailable: boolean,
): boolean {
  return Boolean(backtestBatchRunId) || priorApprovedWriteAvailable;
}

export function promoteRequestProofFlags(
  backtestBatchRunId: string | null,
  priorApprovedWriteAvailable: boolean,
): { backtestBatchRunId: string | null; usePriorApprovedWrites: boolean } {
  return {
    backtestBatchRunId,
    usePriorApprovedWrites: backtestBatchRunId == null && priorApprovedWriteAvailable,
  };
}