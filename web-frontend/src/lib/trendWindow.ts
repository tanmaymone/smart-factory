/** Values for `datetime-local` inputs from an ISO instant. */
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