import { StatusLedBadge, type StatusLedTone } from "@/components/ui/status-led-badge";
import { Badge } from "@/components/ui/badge";
import type { RegistryLifecycle } from "@/lib/types";

function lifecycleTone(lifecycle?: RegistryLifecycle): StatusLedTone | null {
  if (lifecycle === "ACTIVE") return "good";
  if (lifecycle === "VERIFIED") return "warn";
  if (lifecycle === "ARCHIVED") return "fault";
  return "idle";
}

export function LifecycleBadge({ lifecycle }: { lifecycle?: RegistryLifecycle }) {
  const tone = lifecycleTone(lifecycle);
  const label = lifecycle ?? "DRAFT";

  if (tone === "good") {
    return <StatusLedBadge tone="good">{label}</StatusLedBadge>;
  }
  if (tone === "warn") {
    return <StatusLedBadge tone="warn">{label}</StatusLedBadge>;
  }
  if (tone === "fault") {
    return <StatusLedBadge tone="fault">{label}</StatusLedBadge>;
  }
  return <Badge variant="statusIdle">{label}</Badge>;
}