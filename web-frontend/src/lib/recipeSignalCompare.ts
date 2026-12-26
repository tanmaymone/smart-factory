import type { PredicateRef } from "@/lib/recipeReferencedTags";
import type { LiveSignalDto } from "@/lib/recipeTypes";

export function metricValue(signal: LiveSignalDto, metric: PredicateRef["metric"]): number | null {
  if (metric === "VALUE") return signal.value;
  if (metric === "D1") return signal.d1;
  if (metric === "D2") return signal.d2;
  return null;
}

/** Display-only hint: whether reading appears to satisfy the predicate (not authoritative). */
export function predicateAppearsMet(
  signal: LiveSignalDto,
  predicate: PredicateRef,
): boolean | null {
  const v = metricValue(signal, predicate.metric);
  if (v == null || !Number.isFinite(v)) return null;
  const { operator, threshold, low, high } = predicate;
  switch (operator) {
    case "GT":
      return threshold != null && v > threshold;
    case "GTE":
      return threshold != null && v >= threshold;
    case "LT":
      return threshold != null && v < threshold;
    case "LTE":
      return threshold != null && v <= threshold;
    case "BETWEEN":
      return low != null && high != null && v >= low && v <= high;
    case "OUTSIDE":
      return low != null && high != null && (v < low || v > high);
    default:
      return null;
  }
}

export function predicateThresholdLabel(predicate: PredicateRef): string {
  if (predicate.operator === "BETWEEN" || predicate.operator === "OUTSIDE") {
    return `${predicate.low ?? "—"}..${predicate.high ?? "—"}`;
  }
  return String(predicate.threshold ?? "—");
}