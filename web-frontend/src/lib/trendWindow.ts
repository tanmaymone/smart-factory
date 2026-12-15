/** Plant wall clock used by the telemetry drawer (matches chart labels). */
export const PLANT_TIME_ZONE = "Asia/Kolkata";
const PLANT_OFFSET = "+05:30";

/** `datetime-local` value (`YYYY-MM-DDTHH:mm`) for an instant in the plant zone. */
export function isoToPlantDatetimeLocal(iso: string): string {
  const ms = Date.parse(iso);
  if (!Number.isFinite(ms)) return "";
  const parts = new Intl.DateTimeFormat("en-GB", {
    timeZone: PLANT_TIME_ZONE,
    year: "numeric",
    month: "2-digit",
    day: "2-digit",
    hour: "2-digit",
    minute: "2-digit",
    hourCycle: "h23",
  }).formatToParts(new Date(ms));
  const pick = (type: Intl.DateTimeFormatPartTypes) =>
    parts.find((part) => part.type === type)?.value ?? "";
  const hour = pick("hour") === "24" ? "00" : pick("hour");
  return `${pick("year")}-${pick("month")}-${pick("day")}T${hour}:${pick("minute")}`;
}

/** ISO instant from a plant-zone `datetime-local` value. */
export function plantDatetimeLocalToIso(local: string): string {
  const match = /^(\d{4})-(\d{2})-(\d{2})T(\d{2}):(\d{2})$/.exec(local.trim());
  if (!match) return "";
  const ms = Date.parse(`${match[1]}-${match[2]}-${match[3]}T${match[4]}:${match[5]}:00${PLANT_OFFSET}`);
  return Number.isFinite(ms) ? new Date(ms).toISOString() : "";
}

/** Values for `datetime-local` inputs from an ISO instant (browser local zone). */
export function isoToDatetimeLocal(iso: string): string {
  const d = new Date(iso);
  if (!Number.isFinite(d.getTime())) {
    return "";
  }
  const pad = (n: number) => String(n).padStart(2, "0");
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}T${pad(d.getHours())}:${pad(d.getMinutes())}`;
}

/** ISO instant from `datetime-local` (browser local zone). */
export function datetimeLocalToIso(local: string): string {
  if (!local.trim()) {
    return "";
  }
  const ms = Date.parse(local);
  return Number.isFinite(ms) ? new Date(ms).toISOString() : "";
}

export function defaultTrendToIso(): string {
  return new Date().toISOString();
}

export function defaultTrendFromIso(hoursBack: number): string {
  return new Date(Date.now() - hoursBack * 60 * 60 * 1000).toISOString();
}

export function formatTrendWindowSubtitle(fromIso: string, toIso: string): string {
  const from = new Date(fromIso);
  const to = new Date(toIso);
  if (!Number.isFinite(from.getTime()) || !Number.isFinite(to.getTime())) {
    return "Custom range";
  }
  return `${from.toLocaleString()} – ${to.toLocaleString()}`;
}