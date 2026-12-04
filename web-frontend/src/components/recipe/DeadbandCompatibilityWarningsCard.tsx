import Link from "next/link";
import type { SignalCompatibilityWarningDto } from "@/lib/recipeTypes";

export function DeadbandCompatibilityWarningsCard({
  warnings,
  siteId,
  lineId,
}: {
  warnings: SignalCompatibilityWarningDto[];
  siteId: string;
  lineId: string;
}) {
  if (!warnings.length) return null;
  return (
    <section
      className="rounded-lg border border-amber-500/40 bg-amber-500/10 p-4"
      data-testid="deadband-warnings"
    >
      <h3 className="text-sm font-medium text-amber-300">Deadband compatibility</h3>
      <ul className="mt-2 space-y-2 text-sm text-secondary-foreground">
        {warnings.map((w) => (
          <li key={`${w.code}-${w.tagCode}`}>
            <span className="font-mono text-compact">{w.tagCode}</span> · {w.code}: configured{" "}
            {w.configuredDeadband}
            {w.recommendedMaxDeadband != null
              ? ` · recommended ≤ ${w.recommendedMaxDeadband}`
              : ""}{" "}
            · window {w.windowSec}s · min d1 {w.minResolvableD1} / d2 {w.minResolvableD2}.{" "}
            {w.message}
          </li>
        ))}
      </ul>
      <Link
        className="mt-2 inline-block text-sm text-cyan-400"
        href={`/registry?siteId=${encodeURIComponent(siteId)}&lineId=${encodeURIComponent(lineId)}`}
      >
        Tune deadbands in Tag Registry
      </Link>
    </section>
  );
}