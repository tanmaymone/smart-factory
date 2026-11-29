import { hasSampleValue } from "@/lib/telemetryState";

const TIME_ZONE = "Asia/Kolkata";

export function formatTimestamp(value: string | null | undefined): string {
  if (!value) {
    return "—";
  }
  const ms = Date.parse(value);
  if (Number.isNaN(ms)) {
    return "—";
  }
  return new Intl.DateTimeFormat("en-IN", {
    timeZone: TIME_ZONE,
    year: "numeric",
    month: "2-digit",
    day: "2-digit",
    hour: "2-digit",
    minute: "2-digit",
    second: "2-digit",
    hour12: false,
  }).format(new Date(ms));
}

export function formatValue(value: unknown, unit: string): string {
  if (!hasSampleValue(value)) {
    return "";
  }
  let text: string;
  if (typeof value === "number") {
    text = Number.isInteger(value) ? String(value) : value.toFixed(2);
  } else if (typeof value === "boolean") {
    text = value ? "true" : "false";
  } else {
    text = String(value);
  }
  return unit ? `${text} ${unit}` : text;
}

export function formatDeadband(deadband: number | null): string {
  if (deadband == null) {
    return "—";
  }
  return String(deadband);
}

export function formatRelativeAgeMs(ageMs: number | null | undefined): string {
  if (ageMs == null || ageMs < 0 || !Number.isFinite(ageMs)) {
    return "";
  }
  if (ageMs < 1000) {
    return "just now";
  }
  const sec = Math.floor(ageMs / 1000);
  if (sec < 60) {
    return `${sec}s ago`;
  }
  const min = Math.floor(sec / 60);
  if (min < 60) {
    return `${min}m ago`;
  }
  const hr = Math.floor(min / 60);
  return `${hr}h ago`;
}

export function resolveAgeMs(
  timestamp: string | null | undefined,
  ageMs: number | null | undefined,
  nowMs: number,
): number | null {
  if (ageMs != null && ageMs >= 0 && Number.isFinite(ageMs)) {
    return ageMs;
  }
  if (!timestamp) {
    return null;
  }
  const parsed = Date.parse(timestamp);
  if (Number.isNaN(parsed)) {
    return null;
  }
  return Math.max(0, nowMs - parsed);
}
