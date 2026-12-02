import type { WindowPreset } from "@/components/logbook/LogbookMonitorToolbar";

export const MAX_LOGBOOK_WINDOW_MS = 93 * 24 * 60 * 60 * 1000;

export function windowFromPreset(
  preset: WindowPreset,
  customFrom: string,
  customTo: string,
): { from: string; to: string } {
  const to = new Date();
  if (preset === "custom") {
    const fromMs = Date.parse(customFrom);
    const toMs = Date.parse(customTo);
    const end = Number.isFinite(toMs) ? new Date(toMs) : to;
    const start = Number.isFinite(fromMs) ? new Date(fromMs) : new Date(end.getTime() - 12 * 3600_000);
    return { from: start.toISOString(), to: end.toISOString() };
  }
  const hours = preset === "12h" ? 12 : preset === "24h" ? 24 : 24 * 7;
  return { from: new Date(to.getTime() - hours * 3600_000).toISOString(), to: to.toISOString() };
}

export function windowSpanValid(from: string, to: string): string | null {
  if (new Date(from).getTime() > new Date(to).getTime()) return "from must be before to.";
  if (new Date(to).getTime() - new Date(from).getTime() > MAX_LOGBOOK_WINDOW_MS) {
    return "Window cannot exceed 93 days.";
  }
  return null;
}