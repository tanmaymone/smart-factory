import { formatTimestamp } from "@/lib/format";

export function TagAgeCell({
  timestamp,
}: {
  timestamp: string | null;
  ageMs?: number | null;
}) {
  return (
    <span className="mono font-mono tabular-nums text-secondary-foreground">
      {formatTimestamp(timestamp)}
    </span>
  );
}