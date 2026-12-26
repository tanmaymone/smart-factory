import type { ShiftScheduleResponse } from "@/lib/shiftReportTypes";

const WEEKDAY_LABELS = ["Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun"] as const;

export function resolveSiteTimezone(
  schedule: Pick<ShiftScheduleResponse, "timezone"> | null | undefined,
  selectedSiteTimezone: string | null | undefined,
): string | null {
  const fromSchedule = schedule?.timezone?.trim();
  if (fromSchedule) return fromSchedule;
  const fromSite = selectedSiteTimezone?.trim();
  return fromSite || null;
}

export function isValidIanaTimezone(timeZone: string): boolean {
  try {
    Intl.DateTimeFormat(undefined, { timeZone });
    return true;
  } catch {
    return false;
  }
}

export function toLocalTimeSeconds(value: string): string {
  const trimmed = value.trim();
  if (/^\d{2}:\d{2}:\d{2}$/.test(trimmed)) return trimmed;
  if (/^\d{2}:\d{2}$/.test(trimmed)) return `${trimmed}:00`;
  return trimmed;
}

export function weekdayMaskFromSelection(selected: readonly boolean[]): number {
  let mask = 0;
  for (let i = 0; i < 7; i++) {
    if (selected[i]) mask |= 1 << i;
  }
  return mask;
}

export function weekdaySelectionFromMask(mask: number): boolean[] {
  return WEEKDAY_LABELS.map((_, i) => (mask & (1 << i)) !== 0);
}

export function equalNormalizedLocalTimes(a: string, b: string): boolean {
  return toLocalTimeSeconds(a) === toLocalTimeSeconds(b);
}

function partsInZone(ms: number, timeZone: string): Record<string, string> {
  const fmt = new Intl.DateTimeFormat("en-US", {
    timeZone,
    year: "numeric",
    month: "2-digit",
    day: "2-digit",
    hour: "2-digit",
    minute: "2-digit",
    second: "2-digit",
    hourCycle: "h23",
  });
  const out: Record<string, string> = {};
  for (const p of fmt.formatToParts(new Date(ms))) {
    if (p.type !== "literal") out[p.type] = p.value;
  }
  return out;
}

export function siteLocalDateTimeToIso(localDateTime: string, timeZone: string): string | null {
  if (!timeZone || !isValidIanaTimezone(timeZone)) return null;
  const match = /^(\d{4})-(\d{2})-(\d{2})T(\d{2}):(\d{2})$/.exec(localDateTime.trim());
  if (!match) return null;
  const target = {
    year: match[1],
    month: match[2],
    day: match[3],
    hour: match[4],
    minute: match[5],
  };
  const y = Number(target.year);
  const mo = Number(target.month) - 1;
  const d = Number(target.day);
  const hr = Number(target.hour);
  const min = Number(target.minute);
  let guess = Date.UTC(y, mo, d, hr, min, 0);

  for (let step = 0; step < 6; step++) {
    if (Number.isNaN(guess)) return null;
    const p = partsInZone(guess, timeZone);
    if (
      p.year === target.year &&
      p.month === target.month &&
      p.day === target.day &&
      p.hour === target.hour &&
      p.minute === target.minute
    ) {
      return new Date(guess).toISOString();
    }
    const curAsUtc = Date.UTC(+p.year, +p.month - 1, +p.day, +p.hour, +p.minute);
    const wantAsUtc = Date.UTC(y, mo, d, hr, min);
    guess += wantAsUtc - curAsUtc;
    if (step === 5) break;
  }
  return null;
}

export function formatInstantInSiteZone(
  iso: string,
  siteTimezone: string | null,
): { label: string; caption: string } {
  if (!siteTimezone || !isValidIanaTimezone(siteTimezone)) {
    return {
      label: iso,
      caption: siteTimezone ? `Site clock (${siteTimezone}), not this browser` : iso,
    };
  }
  try {
    const label = new Intl.DateTimeFormat(undefined, {
      timeZone: siteTimezone,
      dateStyle: "medium",
      timeStyle: "short",
    }).format(new Date(iso));
    return {
      label,
      caption: `Site clock (${siteTimezone}), not this browser`,
    };
  } catch {
    return { label: iso, caption: `Site clock (${siteTimezone}), not this browser` };
  }
}

export function formatWindowInSiteZone(
  startIso: string,
  endIso: string,
  siteTimezone: string | null,
): { label: string; caption: string } {
  const start = formatInstantInSiteZone(startIso, siteTimezone);
  const end = formatInstantInSiteZone(endIso, siteTimezone);
  return {
    label: `${start.label} → ${end.label}`,
    caption: start.caption,
  };
}

export function siteClockCaption(siteTimezone: string | null): string {
  if (!siteTimezone) return "Site timezone unavailable";
  return `Site clock (${siteTimezone}), not this browser`;
}