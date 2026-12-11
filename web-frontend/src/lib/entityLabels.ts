export const DEFAULT_SITE_LABEL = "Site";
export const DEFAULT_LINE_LABEL = "Line";

export const SITE_LABEL_PRESETS = [
  "Site",
  "Plant",
  "Facility",
  "Mill",
  "Factory",
  "Warehouse",
] as const;

export const LINE_LABEL_PRESETS = ["Line", "Area", "Station", "Floor", "Cell", "Zone"] as const;

export const ENTITY_LABEL_PATTERN = /^[\p{L}]+(?:[\s-][\p{L}]+)*$/u;
export const ENTITY_LABEL_MIN = 2;
export const ENTITY_LABEL_MAX = 24;

export type ResolvedEntityLabels = {
  siteLabel: string;
  lineLabel: string;
};

export function normalizeEntityLabel(raw: string | null | undefined, fallback: string): string {
  const trimmed = (raw ?? "").trim();
  return trimmed.length > 0 ? trimmed : fallback;
}

export function resolveEntityLabels(
  site?: { siteLabel?: string | null; lineLabel?: string | null } | null,
): ResolvedEntityLabels {
  return {
    siteLabel: normalizeEntityLabel(site?.siteLabel, DEFAULT_SITE_LABEL),
    lineLabel: normalizeEntityLabel(site?.lineLabel, DEFAULT_LINE_LABEL),
  };
}

export function entityLabelPatternOk(value: string): boolean {
  const trimmed = value.trim();
  if (trimmed.length < ENTITY_LABEL_MIN || trimmed.length > ENTITY_LABEL_MAX) {
    return false;
  }
  return ENTITY_LABEL_PATTERN.test(trimmed);
}

export function stepOneTitle(labels: ResolvedEntityLabels): string {
  return `${labels.siteLabel} & ${labels.lineLabel.toLowerCase()}`;
}

export function entityColumnHeader(labels: ResolvedEntityLabels): string {
  return `${labels.siteLabel} / ${labels.lineLabel}`;
}

export function registryCreateScopeLine(
  labels: ResolvedEntityLabels,
  siteId: string,
  lineId: string,
): string {
  return `This tag will be added to ${labels.siteLabel} ${siteId} / ${labels.lineLabel} ${lineId}.`;
}

/** Lowercase entity word for mid-sentence copy (not title case). */
export function entityWordLower(word: string): string {
  return word.toLowerCase();
}

export function entityLabelPlural(word: string): string {
  const lower = word.toLowerCase();
  if (lower.endsWith("y") && lower.length > 1 && !/[aeiou]y$/i.test(word)) {
    return `${lower.slice(0, -1)}ies`;
  }
  if (/(s|x|z|ch|sh)$/i.test(lower)) {
    return `${lower}es`;
  }
  return `${lower}s`;
}

export function entityPairConjunction(labels: ResolvedEntityLabels): string {
  return `${entityWordLower(labels.siteLabel)} and ${entityWordLower(labels.lineLabel)}`;
}

export function registerNewScopeModeLabel(labels: ResolvedEntityLabels): string {
  return `Register new ${entityWordLower(labels.siteLabel)} / ${entityWordLower(labels.lineLabel)}`;
}

export function customizeDisplayLabelsSummary(labels: ResolvedEntityLabels): string {
  return `Customize display labels (${entityColumnHeader(labels)})`;
}

export function emptyCatalogOnboardingHint(labels: ResolvedEntityLabels): string {
  return `No ${entityLabelPlural(labels.siteLabel)} in the catalog yet — register your first ${entityPairConjunction(labels)} below.`;
}

export function pickValidScopeHeaderHint(labels: ResolvedEntityLabels): string {
  return `Pick a valid ${entityPairConjunction(labels)} in the header, or switch to Register new.`;
}

export function registerParentPickHint(labels: ResolvedEntityLabels): string {
  return `Create a new ${entityWordLower(labels.siteLabel)} or add a ${entityWordLower(labels.lineLabel)} under an existing one.`;
}

export function newScopeOptionLabel(labels: ResolvedEntityLabels): string {
  return `New ${entityWordLower(labels.siteLabel)}`;
}

export function siteForNewLineField(labels: ResolvedEntityLabels): string {
  return `${labels.siteLabel} for new ${entityWordLower(labels.lineLabel)}`;
}

export function scopePairEmptyMessage(labels: ResolvedEntityLabels): string {
  return `No tag mappings for this ${entityPairConjunction(labels)}.`;
}

export function telemetryScopeEmptyMessage(labels: ResolvedEntityLabels): string {
  return `No tags for this ${entityPairConjunction(labels)} yet.`;
}

export function catalogNoLinesConfigured(labels: ResolvedEntityLabels): string {
  return `No ${entityLabelPlural(labels.lineLabel)} configured.`;
}

export function switcherNoSitesPlaceholder(labels: ResolvedEntityLabels): string {
  return `No ${entityLabelPlural(labels.siteLabel)}`;
}

export function switcherNoLinesPlaceholder(labels: ResolvedEntityLabels): string {
  return `No ${entityLabelPlural(labels.lineLabel)}`;
}

export function saveDisplayWordsNotice(labels: ResolvedEntityLabels): string {
  return `Display words saved. Switcher labels update for this ${entityWordLower(labels.siteLabel)}.`;
}

export function scopeSettingsDescription(labels: ResolvedEntityLabels): string {
  return `${labels.siteLabel} and ${labels.lineLabel} display words for the control room UI.`;
}

export function deleteSiteMenuLabel(labels: ResolvedEntityLabels): string {
  return `Delete ${entityWordLower(labels.siteLabel)}`;
}

export function deleteLineMenuLabel(labels: ResolvedEntityLabels): string {
  return `Delete ${entityWordLower(labels.lineLabel)}`;
}

export function deleteSiteDialogTitle(labels: ResolvedEntityLabels, siteCode: string): string {
  return `Delete ${entityWordLower(labels.siteLabel)} ${siteCode}`;
}

export function deleteLineDialogTitle(labels: ResolvedEntityLabels, lineCode: string): string {
  return `Delete ${entityWordLower(labels.lineLabel)} ${lineCode}`;
}

export function edgeOnlineForScopeMessage(labels: ResolvedEntityLabels): string {
  return `Edge collector is ONLINE for this ${entityWordLower(labels.siteLabel)}.`;
}

export function parentsMustBeActiveMessage(labels: ResolvedEntityLabels): string {
  return `Live SSE and writes require ACTIVE ${entityPairConjunction(labels)}.`;
}

export function activateParentsDescription(labels: ResolvedEntityLabels): string {
  return `Promotes ${entityPairConjunction(labels)}, and saved tags to ACTIVE when probes pass. Use Activate anyway only for deliberate cutover.`;
}

export function registrySitesEmpty(labels: ResolvedEntityLabels): string {
  return `No ${entityLabelPlural(labels.siteLabel)} registered yet.`;
}

export function loadingScopeCatalogMessage(labels: ResolvedEntityLabels): string {
  return `Loading ${entityPairConjunction(labels)}…`;
}

export function invalidScopeCodeNotice(labels: ResolvedEntityLabels): string {
  return `Use a ${entityWordLower(labels.siteLabel)} or ${entityWordLower(labels.lineLabel)} code that matches the edge site id pattern.`;
}

export function createSiteBeforeLineNotice(labels: ResolvedEntityLabels): string {
  return `Pick or create a ${entityWordLower(labels.siteLabel)} before creating a ${entityWordLower(labels.lineLabel)}.`;
}

export function lineDisplayNamePlaceholder(labels: ResolvedEntityLabels): string {
  return `${labels.lineLabel} display name`;
}

export function scopeMustBeActiveForCommands(labels: ResolvedEntityLabels): string {
  return `${labels.siteLabel} and ${labels.lineLabel} must be ACTIVE before applying commands.`;
}

export function tagNotOnScopeMessage(labels: ResolvedEntityLabels): string {
  return `Tag is not registered on this ${entityWordLower(labels.lineLabel)}.`;
}

export function registryImportScopeDescription(
  labels: ResolvedEntityLabels,
  siteId: string,
  lineId: string,
): string {
  return `Paste JSON or CSV for ${entityWordLower(labels.siteLabel)} ${siteId} / ${entityWordLower(labels.lineLabel)} ${lineId}. Rows default to DRAFT via batch upsert. Include endpointUrl per row when not in the file.`;
}

export function logbookSelectedLineLabel(labels: ResolvedEntityLabels): string {
  return `Selected ${entityWordLower(labels.lineLabel)}`;
}

export function logbookAllLinesInSiteLabel(labels: ResolvedEntityLabels): string {
  return `All ${entityLabelPlural(labels.lineLabel)} in ${entityWordLower(labels.siteLabel)}`;
}

export function logbookSelectSiteBeforeZip(labels: ResolvedEntityLabels): string {
  return `Select a ${entityWordLower(labels.siteLabel)} before downloading batch ZIP.`;
}

export function lineProcessProfileEmptyHint(labels: ResolvedEntityLabels): string {
  return `Not configured yet — define process context for this ${entityWordLower(labels.lineLabel)}.`;
}

export function linePolicyLabel(labels: ResolvedEntityLabels): string {
  return `${labels.lineLabel} policy`;
}

export function toggleLinePolicyLabel(labels: ResolvedEntityLabels): string {
  return `Toggle ${entityWordLower(labels.lineLabel)} policy`;
}

export function saveLineProcessProfileLabel(labels: ResolvedEntityLabels): string {
  return `Save ${entityWordLower(labels.lineLabel)} process profile`;
}

export function logbookSiteScopedLabel(labels: ResolvedEntityLabels): string {
  return `${labels.siteLabel} scoped`;
}

export function logbookAllSitesLabel(labels: ResolvedEntityLabels): string {
  return `All ${entityLabelPlural(labels.siteLabel)}`;
}

export function logbookSelectedSiteOnlyLabel(labels: ResolvedEntityLabels): string {
  return `Selected ${entityWordLower(labels.siteLabel)} only`;
}

export function logbookQrBatchHint(labels: ResolvedEntityLabels): string {
  return `Batch ZIPs group PNGs by ${entityWordLower(labels.lineLabel)} and area. Pick an area to download only that pack.`;
}