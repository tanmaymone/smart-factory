import { DEFAULT_LINE_LABEL, DEFAULT_SITE_LABEL, stepOneTitle, type ResolvedEntityLabels } from "@/lib/entityLabels";
import type { SiteInfo } from "@/lib/sites";

export type Step1Mode = "existing" | "register";

export const REGISTER_NEW_SITE = "__new_site__" as const;

export const ONBOARDING_STEP_TAIL_LABELS = ["Endpoint", "Tags", "Activate & Verify"] as const;

export type RegisterSiteDraft = {
  siteCode: string;
  siteName: string;
  siteTimezone: string;
  siteLabel: string;
  lineLabel: string;
};

export type RegisterLineDraft = {
  lineCode: string;
  lineName: string;
};

export type Step1CreatePayload = {
  which: "site" | "line";
  siteCode: string;
  siteName: string;
  siteTimezone: string;
  siteLabel: string;
  lineLabel: string;
  lineCode: string;
  lineName: string;
  parentSiteCode: string;
};

export function emptyRegisterSiteDraft(): RegisterSiteDraft {
  return {
    siteCode: "",
    siteName: "",
    siteTimezone: "Asia/Kolkata",
    siteLabel: DEFAULT_SITE_LABEL,
    lineLabel: DEFAULT_LINE_LABEL,
  };
}

export function emptyRegisterLineDraft(): RegisterLineDraft {
  return { lineCode: "", lineName: "" };
}

export function catalogPairExists(sites: SiteInfo[], siteId: string, lineId: string): boolean {
  const site = sites.find((entry) => entry.id === siteId);
  return Boolean(site?.lines.find((entry) => entry.id === lineId));
}

export function defaultStep1Mode(sites: SiteInfo[], siteId: string, lineId: string): Step1Mode {
  return catalogPairExists(sites, siteId, lineId) ? "existing" : "register";
}

export function siteCodeInCatalog(sites: SiteInfo[], code: string): boolean {
  const trimmed = code.trim();
  if (!trimmed) return false;
  return sites.some((entry) => entry.id === trimmed);
}

export function lineCodeInCatalog(sites: SiteInfo[], parentSiteId: string, code: string): boolean {
  const trimmed = code.trim();
  if (!trimmed || !parentSiteId.trim()) return false;
  const site = sites.find((entry) => entry.id === parentSiteId);
  return Boolean(site?.lines.find((entry) => entry.id === trimmed));
}

export function onboardingStepLabels(entityLabels: ResolvedEntityLabels): readonly string[] {
  return [stepOneTitle(entityLabels), ...ONBOARDING_STEP_TAIL_LABELS];
}