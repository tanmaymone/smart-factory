import type { HelpCopyVars } from "@/lib/help/types";

const PLACEHOLDER_SITE = "{siteLabel}";
const PLACEHOLDER_LINE = "{lineLabel}";

export function interpolateHelpCopy(
  text: string,
  labels?: HelpCopyVars,
): string {
  const site = labels?.siteLabel?.trim() || "Site";
  const line = labels?.lineLabel?.trim() || "Line";
  return text
    .replaceAll(PLACEHOLDER_SITE, site)
    .replaceAll(PLACEHOLDER_LINE, line);
}