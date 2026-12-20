import { formatRelativeAgeMs } from "@/lib/format";
import { isValidIanaTimezone } from "@/lib/shiftReportTime";

export type RecipeInstantDisplay = {
  /** Primary line (site-local clock). */
  label: string;
  /** Relative age, e.g. "3m ago". */
  relative: string;
  /** Full timestamp for title/tooltip (site-local with seconds + UTC). */
  utcTitle: string;
};

function ymdInZone(ms: number, timeZone: string): string {
  const fmt = new Intl.DateTimeFormat("en-CA", {
    timeZone,
    year: "numeric",
    month: "2-digit",
    day: "2-digit",
  });
  return fmt.format(new Date(ms));
}

function formatSiteLocalWithSeconds(iso: string, timeZone: string): string {
  const ms = Date.parse(iso);
  if (Number.isNaN(ms)) return iso;
  return new Intl.DateTimeFormat(undefined, {
    timeZone,
    year: "numeric",
    month: "short",
    day: "numeric",
    hour: "numeric",
    minute: "2-digit",
    second: "2-digit",
    hour12: true,
  }).format(new Date(ms));
}

export function formatRecipeTriggeredAt(
  triggeredAt: string,
  siteTimezone: string | null,
  nowMs: number = Date.now(),
): RecipeInstantDisplay {
  const parsed = Date.parse(triggeredAt);
  const ageMs = Number.isNaN(parsed) ? null : Math.max(0, nowMs - parsed);
  const relative = formatRelativeAgeMs(ageMs);

  const tz = siteTimezone?.trim();
  if (!tz || !isValidIanaTimezone(tz) || Number.isNaN(parsed)) {
    return {
      label: triggeredAt,
      relative: relative || "",
      utcTitle: triggeredAt,
    };
  }

  const eventMs = parsed;
  const isToday = ymdInZone(eventMs, tz) === ymdInZone(nowMs, tz);
  const timeLabel = new Intl.DateTimeFormat(undefined, {
    timeZone: tz,
    hour: "numeric",
    minute: "2-digit",
    second: "2-digit",
    hour12: true,
  }).format(new Date(eventMs));

  const dateLabel = new Intl.DateTimeFormat(undefined, {
    timeZone: tz,
    month: "short",
    day: "numeric",
    year: "numeric",
  }).format(new Date(eventMs));

  const label = isToday ? timeLabel : `${dateLabel}, ${timeLabel}`;
  const utcTitle = `${formatSiteLocalWithSeconds(triggeredAt, tz)} (site) · ${triggeredAt}`;

  return {
    label,
    relative: relative || "",
    utcTitle,
  };
}