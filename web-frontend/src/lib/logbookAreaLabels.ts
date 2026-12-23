import type { ResolvedEntityLabels } from "@/lib/entityLabels";

export function logbookQrBatchHint(
  entityLabels: ResolvedEntityLabels,
  lineId: string,
  _lineName?: string | null,
): string {
  const lineWord = entityLabels.lineLabel.toLowerCase();
  return `Batch ZIP uses registry ${lineWord} folders (${lineId}/equipment_id.png). Scope follows the header site and ${lineWord} selection.`;
}