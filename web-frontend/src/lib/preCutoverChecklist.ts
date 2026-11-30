import type { ChecklistCategory, PreCutoverChecklistItem } from "@/lib/types";

export const CHECKLIST_SIGNOFF_KEY = "sf-checklist-signoff";
const LEGACY_SIGNOFF_KEY = "sf-m36-checklist-signoff";

export type ChecklistFilterMode = "all" | "remaining";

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

/** Treats shell/curl/docker/psql-style strings as copyable snippets; prose stays plain text. */
export function snippetKind(command: string | null | undefined): "copyable" | "prose" | "none" {
  if (!command || !command.trim()) return "none";
  const trimmed = command.trim();
  const commandLike =
    /^(curl\.exe|curl|docker|mosquitto_sub|psql)\b/i.test(trimmed)
    || /^(GET|POST|PUT|DELETE)\s+\/api\//i.test(trimmed);
  return commandLike ? "copyable" : "prose";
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
  return items.filter((item) => !signed[item.id]);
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