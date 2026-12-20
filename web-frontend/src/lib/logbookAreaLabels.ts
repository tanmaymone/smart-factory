import { entityLabelPlural, type ResolvedEntityLabels } from "@/lib/entityLabels";

export type LogbookAreaLabelInput = {
  lineLabel: string;
  lineName?: string | null;
  lineId?: string | null;
};

function lineLabelIsArea(lineLabel: string): boolean {
  return lineLabel.trim().toLowerCase() === "area";
}

function lineScopeContainsAreaToken(lineName?: string | null, lineId?: string | null): boolean {
  const id = (lineId ?? "").trim();
  const name = (lineName ?? "").trim();
  if (/\barea\b/i.test(id)) return true;
  if (/\barea\b/i.test(name)) return true;
  return false;
}

/** UI word for `logbook_area` (never the registry `lineLabel`). */
export function logbookAreaWord(input: LogbookAreaLabelInput): string {
  const label = (input.lineLabel ?? "Line").trim();
  if (lineLabelIsArea(label) || lineScopeContainsAreaToken(input.lineName, input.lineId)) {
    return "Zone";
  }
  if (label.toLowerCase() === "zone") {
    return "Section";
  }
  return "Area";
}

export function logbookAreaWordPlural(input: LogbookAreaLabelInput): string {
  return entityLabelPlural(logbookAreaWord(input));
}

export function logbookAllAreasLabel(input: LogbookAreaLabelInput): string {
  return `All ${logbookAreaWordPlural(input)}`;
}

export function logbookQrBatchHint(
  entityLabels: ResolvedEntityLabels,
  lineId: string,
  lineName?: string | null,
): string {
  const areaWord = logbookAreaWord({
    lineLabel: entityLabels.lineLabel,
    lineName,
    lineId,
  }).toLowerCase();
  const lineWord = entityLabels.lineLabel.toLowerCase();
  return `Batch ZIPs organize PNGs into ${lineId}/${areaWord} folders. Pick an ${areaWord} to download only that pack.`;
}