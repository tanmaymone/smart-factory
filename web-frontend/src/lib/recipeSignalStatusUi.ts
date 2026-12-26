import type { StatusLedTone } from "@/components/ui/status-led-badge";

export function liveSignalStatusLabel(status: string): string {
  switch (status) {
    case "VALID":
      return "Valid";
    case "WARMING_UP":
      return "Warming up";
    case "RESET":
      return "Window reset";
    case "STALE":
      return "Stale";
    case "REPLAY":
      return "Replay";
    default:
      return status.replace(/_/g, " ");
  }
}

export function liveSignalStatusTone(status: string): StatusLedTone {
  switch (status) {
    case "VALID":
      return "good";
    case "WARMING_UP":
    case "STALE":
      return "warn";
    case "RESET":
    case "REPLAY":
      return "idle";
    default:
      return "idle";
  }
}