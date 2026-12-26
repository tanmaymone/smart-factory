import type { StatusLedTone } from "@/components/ui/status-led-badge";

export function runStatusTone(status: string): StatusLedTone {
  if (status === "SENT") return "good";
  if (status === "FAILED") return "fault";
  if (status === "CLAIMED" || status === "DISPATCHING") return "warn";
  return "idle";
}

export function aiStatusTone(status: string): StatusLedTone {
  if (status === "OK") return "good";
  if (status === "FAILED") return "fault";
  if (
    status === "PENDING" ||
    status === "SKIPPED" ||
    status === "UNAVAILABLE"
  ) {
    return "warn";
  }
  return "idle";
}

export function deliveryOutcomeTone(outcome: string): StatusLedTone {
  if (outcome === "SENT") return "good";
  if (outcome === "SMTP_FAILED") return "fault";
  return "idle";
}