import type { RegistryDeletePreview } from "@/lib/types";

export const DEMO_SITE_IDS = new Set(["INDORE", "PUNE"]);

export function hasDemoSeedSites(siteIds: string[]): boolean {
  return siteIds.some((id) => DEMO_SITE_IDS.has(id));
}

export function registryDeleteImpactSentence(
  preview: RegistryDeletePreview,
  kind: "site" | "line" | "demo",
): string {
  if (kind === "line" && preview.lineCode) {
    return `Deleting ${preview.lineCode} on ${preview.siteCode} will permanently remove ${preview.tagCount} tag mapping${preview.tagCount === 1 ? "" : "s"}. Historical telemetry and command audit logs will be preserved.`;
  }
  if (kind === "demo") {
    return "This will permanently remove demo sites INDORE and PUNE, including all lines, tag mappings, and edge tokens seeded for local testing. Historical telemetry and command audit logs will be preserved.";
  }
  return `Deleting ${preview.siteCode} will permanently remove ${preview.lineCount} line${preview.lineCount === 1 ? "" : "s"}, ${preview.tagCount} tag mapping${preview.tagCount === 1 ? "" : "s"}, and ${preview.activeEdgeTokenCount} edge token${preview.activeEdgeTokenCount === 1 ? "" : "s"}. Historical telemetry and command audit logs will be preserved.`;
}

export function registryDeleteConfirmEnabled(
  preview: RegistryDeletePreview,
  typed: string,
  confirmCode: string,
): boolean {
  if (preview.blockers.length > 0) return false;
  return typed.trim() === confirmCode;
}