import type { HmiElement } from "@/lib/hmiTypes";

export function newGroupId(): string {
  return `grp_${Math.random().toString(36).slice(2, 10)}`;
}

export function expandSelectionIds(elements: HmiElement[], ids: string[]): string[] {
  const groupKeys = new Set<string>();
  for (const id of ids) {
    const el = elements.find((e) => e.id === id);
    if (el?.groupId) groupKeys.add(el.groupId);
  }
  if (groupKeys.size === 0) return ids;
  const out = new Set(ids);
  for (const el of elements) {
    if (el.groupId && groupKeys.has(el.groupId)) out.add(el.id);
  }
  return [...out];
}

export function selectionHasGroup(elements: HmiElement[], selectedIds: string[]): boolean {
  for (const id of selectedIds) {
    const el = elements.find((e) => e.id === id);
    if (el?.groupId) return true;
  }
  return false;
}

export function assignGroup(elements: HmiElement[], selectedIds: string[]): HmiElement[] {
  if (selectedIds.length < 2) return elements;
  const groupId = newGroupId();
  const sel = new Set(selectedIds);
  return elements.map((el) => (sel.has(el.id) ? { ...el, groupId } : el));
}

export function removeGroup(elements: HmiElement[], selectedIds: string[]): HmiElement[] {
  const groupKeys = new Set<string>();
  for (const id of selectedIds) {
    const el = elements.find((e) => e.id === id);
    if (el?.groupId) groupKeys.add(el.groupId);
  }
  if (groupKeys.size === 0) {
    const sel = new Set(selectedIds);
    return elements.map((el) => (sel.has(el.id) ? { ...el, groupId: null } : el));
  }
  return elements.map((el) =>
    el.groupId && groupKeys.has(el.groupId) ? { ...el, groupId: null } : el,
  );
}

export function remapGroupIdsOnDuplicate(source: HmiElement[]): Map<string, string> {
  const map = new Map<string, string>();
  for (const el of source) {
    if (el.groupId && !map.has(el.groupId)) map.set(el.groupId, newGroupId());
  }
  return map;
}