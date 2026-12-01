import type { QrScanGrantRecord } from "@/lib/logbookTypes";

/** UX safeguard after camera scan — not a security boundary. */
const STORAGE_KEY = "sf-round-qr-grant:v1";
const GRANT_TTL_MS = 4 * 60 * 60 * 1000;

function readGrant(): QrScanGrantRecord | null {
  if (typeof sessionStorage === "undefined") return null;
  try {
    const raw = sessionStorage.getItem(STORAGE_KEY);
    if (!raw) return null;
    const parsed = JSON.parse(raw) as QrScanGrantRecord;
    if (Date.now() > parsed.expiresAt) {
      sessionStorage.removeItem(STORAGE_KEY);
      return null;
    }
    return parsed;
  } catch {
    return null;
  }
}

export function grantQrScan(token: string): void {
  const now = Date.now();
  const record: QrScanGrantRecord = {
    token: token.trim(),
    grantedAt: now,
    expiresAt: now + GRANT_TTL_MS,
  };
  sessionStorage.setItem(STORAGE_KEY, JSON.stringify(record));
}

export function hasValidQrGrant(qrToken: string): boolean {
  const grant = readGrant();
  return grant != null && grant.token === qrToken.trim();
}

export function extractQrTokenFromScan(pathToken: string): string {
  return pathToken.trim();
}

export type RangeHint = "ok" | "below" | "above";

export function evaluateRangeHint(
  valueText: string,
  minValue: number | null,
  maxValue: number | null,
): RangeHint {
  const trimmed = valueText.trim();
  if (!trimmed) return "ok";
  const n = Number(trimmed);
  if (!Number.isFinite(n)) return "ok";
  if (minValue != null && n < minValue) return "below";
  if (maxValue != null && n > maxValue) return "above";
  return "ok";
}

export function filterBlankEntries<T extends { valueText: string }>(entries: T[]): T[] {
  return entries.filter((e) => e.valueText.trim() !== "");
}