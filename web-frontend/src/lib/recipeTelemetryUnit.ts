/** Normalize common registry unit typos for display (frontend-only). */
export function formatTelemetryUnit(unit: string | null | undefined): string | null {
  if (unit == null) return null;
  const trimmed = unit.trim();
  if (!trimmed) return null;
  const key = trimmed.toLowerCase().replace(/\s+/g, "");
  if (key === "celcius" || key === "celsius") return "°C";
  if (key === "fahrenheit") return "°F";
  return trimmed;
}