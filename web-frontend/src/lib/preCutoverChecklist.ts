import type { ChecklistCategory, PreCutoverChecklistItem } from "@/lib/types";

export const CHECKLIST_SIGNOFF_KEY = "sf-checklist-signoff";
export const CHECKLIST_SHELL_KEY = "sf-checklist-shell";
export const CHECKLIST_STEP_FILTER_KEY = "sf-checklist-step-filter";
const LEGACY_SIGNOFF_KEY = "sf-m36-checklist-signoff";

export type ChecklistFilterMode = "all" | "remaining" | "verified";
export type ChecklistShell = "bash" | "powershell";

export function signOffStorageKey(siteId: string): string {
  return `${CHECKLIST_SIGNOFF_KEY}:${siteId.trim()}`;
}

export function legacySignOffStorageKey(siteId: string, lineId: string): string {
  return `${LEGACY_SIGNOFF_KEY}:${siteId.trim()}:${lineId.trim()}`;
}

export function severityBadgeLabel(
  severity: PreCutoverChecklistItem["severity"],
): "Required" | "Recommended" {
  return severity === "CUTOVER_BLOCKER" ? "Required" : "Recommended";
}

export function allItemsRequired(items: PreCutoverChecklistItem[]): boolean {
  return items.length > 0 && items.every((item) => item.severity === "CUTOVER_BLOCKER");
}

export const CATEGORY_SHORT_LABEL: Record<ChecklistCategory, string> = {
  OPC_UA_SECURITY: "OPC UA",
  MQTT_BROKER_SECURITY: "MQTT",
  HEARTBEAT_AND_STALENESS: "Heartbeat",
  TIMESCALEDB_RETENTION: "Timescale",
  EDGE_PROVISIONING: "Edge",
};

export function categoriesForWizardStep(step: 1 | 2 | 3 | 4): ChecklistCategory[] | null {
  if (step === 4) return null;
  if (step === 1) return ["EDGE_PROVISIONING"];
  if (step === 2) return ["OPC_UA_SECURITY"];
  return ["MQTT_BROKER_SECURITY", "HEARTBEAT_AND_STALENESS"];
}

const DEV_MARKERS = /Prosys|Generate-DevTls|mosquitto-test\.conf|local Prosys/i;

export function hasDevSimulatorMarkers(text: string): boolean {
  return DEV_MARKERS.test(text);
}

export function devSimulatorNoteLabel(description: string, currentDevPosture: string): string | null {
  if (!hasDevSimulatorMarkers(`${description}\n${currentDevPosture}`)) return null;
  if (/simulator|Prosys/i.test(description)) return "Dev simulator note";
  return "Production differs from local dev";
}

/** Treats shell/curl/docker/psql-style strings as copyable snippets; prose stays plain text. */
export function snippetKind(command: string | null | undefined): "copyable" | "prose" | "none" {
  if (!command || !command.trim()) return "none";
  const trimmed = command.trim();
  const commandLike =
    /^(curl\.exe|curl|docker|mosquitto_sub|psql)\b/i.test(trimmed)
    || /^(GET|POST|PUT|DELETE)\s+\/api\//i.test(trimmed);
  return commandLike ? "copyable" : "prose";
}

export function splitPassCriteria(text: string): string[] {
  if (!text.trim()) return [];
  return text
    .split(";")
    .map((part) => part.trim())
    .filter(Boolean);
}

export function interpolateChecklistSiteId(command: string, siteId: string): string {
  const id = siteId.trim();
  if (!id) return command;
  return command.replaceAll("<siteId>", id).replaceAll("{siteId}", id);
}

export function formatSnippetForShell(command: string, shell: ChecklistShell): string {
  let out = command.replace(/\bcurl\.exe\b/g, "curl");
  if (shell === "powershell") {
    out = out.replace(/"(\$)([A-Z][A-Z0-9_]+)"/g, '"$env:$2"');
  }
  return out;
}

export function snippetContextLabel(command: string): string {
  const c = command.trim();
  if (/127\.0\.0\.1:8081/.test(c)) return "Run on plant PC (loopback)";
  if (/\bmosquitto_sub\b/i.test(c) || /\s-p\s+8883\b/.test(c)) {
    return "Run on broker / cloud host";
  }
  if (/localhost:8080|docker compose/i.test(c)) return "Run on cloud / dev host";
  return "Manual verification";
}

export function detectDefaultShell(): ChecklistShell {
  if (typeof navigator === "undefined") return "bash";
  const ua = navigator.userAgent;
  const platform = navigator.platform ?? "";
  if (/Win/i.test(platform) || /Windows/i.test(ua)) return "powershell";
  return "bash";
}

export function loadChecklistShellPreference(): ChecklistShell | null {
  try {
    const raw = sessionStorage.getItem(CHECKLIST_SHELL_KEY);
    if (raw === "bash" || raw === "powershell") return raw;
  } catch {
    // ignore
  }
  return null;
}

export function saveChecklistShellPreference(shell: ChecklistShell): void {
  try {
    sessionStorage.setItem(CHECKLIST_SHELL_KEY, shell);
  } catch {
    // ignore
  }
}

export function buildSignOffMarkdown(
  items: PreCutoverChecklistItem[],
  signed: Record<string, boolean>,
  siteId: string,
  actorId?: string,
  generatedAt: string = new Date().toISOString(),
): string {
  const site = siteId.trim() || "(no site selected)";
  const lines: string[] = [
    `# Pre-cutover checklist sign-off`,
    ``,
    `- **Site:** ${site}`,
    `- **Generated:** ${generatedAt}`,
  ];
  if (actorId?.trim()) {
    lines.push(`- **Reviewed by:** ${actorId.trim()}`);
  }
  lines.push(``);
  const checked = items.filter((item) => signed[item.id]);
  const unchecked = items.filter((item) => !signed[item.id]);
  lines.push(`## Verified (${checked.length}/${items.length})`);
  if (checked.length === 0) lines.push(`- _(none)_`);
  else {
    for (const item of checked) {
      lines.push(`- [x] **${item.title}** (${CATEGORY_SHORT_LABEL[item.category]})`);
    }
  }
  lines.push(``);
  lines.push(`## Remaining`);
  if (unchecked.length === 0) lines.push(`- _(none)_`);
  else {
    for (const item of unchecked) {
      lines.push(`- [ ] **${item.title}** (${CATEGORY_SHORT_LABEL[item.category]})`);
    }
  }
  return lines.join("\n");
}

export function checklistProgress(
  items: PreCutoverChecklistItem[],
  signed: Record<string, boolean>,
): { checked: number; total: number } {
  const total = items.length;
  const checked = items.filter((item) => Boolean(signed[item.id])).length;
  return { checked, total };
}

export function domainProgress(
  rows: PreCutoverChecklistItem[],
  signed: Record<string, boolean>,
): { checked: number; total: number } {
  const total = rows.length;
  const checked = rows.filter((item) => Boolean(signed[item.id])).length;
  return { checked, total };
}

export function filterChecklistItems(
  items: PreCutoverChecklistItem[],
  signed: Record<string, boolean>,
  mode: ChecklistFilterMode,
): PreCutoverChecklistItem[] {
  if (mode === "all") return items;
  if (mode === "remaining") return items.filter((item) => !signed[item.id]);
  return items.filter((item) => Boolean(signed[item.id]));
}

export function applyStepRelevantFilter(
  items: PreCutoverChecklistItem[],
  wizardStep: 1 | 2 | 3 | 4,
  stepFilterOn: boolean,
): PreCutoverChecklistItem[] {
  if (!stepFilterOn || wizardStep === 4) return items;
  const cats = categoriesForWizardStep(wizardStep);
  if (!cats) return items;
  const set = new Set(cats);
  return items.filter((item) => set.has(item.category));
}

export function groupByCategory(
  items: PreCutoverChecklistItem[],
  order: ChecklistCategory[],
): Map<ChecklistCategory, PreCutoverChecklistItem[]> {
  const map = new Map<ChecklistCategory, PreCutoverChecklistItem[]>();
  for (const category of order) {
    map.set(category, []);
  }
  for (const item of items) {
    const bucket = map.get(item.category) ?? [];
    bucket.push(item);
    map.set(item.category, bucket);
  }
  return map;
}

export function loadChecklistSignOff(siteId: string, lineId: string): Record<string, boolean> {
  if (!siteId.trim()) return {};
  try {
    const key = signOffStorageKey(siteId);
    const raw = localStorage.getItem(key);
    if (raw) return JSON.parse(raw) as Record<string, boolean>;
    const legacy = localStorage.getItem(legacySignOffStorageKey(siteId, lineId))
      ?? sessionStorage.getItem(legacySignOffStorageKey(siteId, lineId));
    if (legacy) {
      const parsed = JSON.parse(legacy) as Record<string, boolean>;
      localStorage.setItem(key, JSON.stringify(parsed));
      return parsed;
    }
  } catch {
    return {};
  }
  return {};
}

export function saveChecklistSignOff(
  siteId: string,
  signed: Record<string, boolean>,
): void {
  if (!siteId.trim()) return;
  try {
    localStorage.setItem(signOffStorageKey(siteId), JSON.stringify(signed));
  } catch {
    // quota or private mode — ignore
  }
}

export function resetChecklistSignOff(siteId: string): void {
  if (!siteId.trim()) return;
  try {
    localStorage.removeItem(signOffStorageKey(siteId));
  } catch {
    // ignore
  }
}