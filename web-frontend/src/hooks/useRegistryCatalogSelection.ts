"use client";

import { useCallback, useEffect, useRef, useState } from "react";
import { usePathname, useRouter, useSearchParams } from "next/navigation";
import { listLines, listSites } from "@/lib/registryApi";
import { normalizeLineCode, normalizeSiteCode } from "@/lib/registryNormalize";
import { DEFAULT_LINE_LABEL, DEFAULT_SITE_LABEL } from "@/lib/entityLabels";
import {
  catalogForNavigation,
  resolveCatalogSelection,
  resolveSelection,
  shouldSyncSiteLineUrl,
  type LineInfo,
  type Selection,
  type SiteInfo,
} from "@/lib/sites";

function toCatalog(
  sites: {
    siteCode?: string;
    siteId?: string;
    name: string;
    timezone: string;
    siteLabel?: string;
    lineLabel?: string;
    lifecycle: SiteInfo["lifecycle"];
  }[],
  lines: { siteCode: string; lineCode?: string; lineId?: string; name: string; lifecycle: LineInfo["lifecycle"] }[],
): SiteInfo[] {
  return sites.map((site) => {
    const id = normalizeSiteCode(site);
    return {
      id,
      name: site.name,
      timezone: site.timezone,
      siteLabel: site.siteLabel ?? DEFAULT_SITE_LABEL,
      lineLabel: site.lineLabel ?? DEFAULT_LINE_LABEL,
      lifecycle: site.lifecycle,
      lines: lines
        .filter((line) => line.siteCode === id)
        .map((line) => ({
          id: normalizeLineCode(line),
          name: line.name,
          lifecycle: line.lifecycle,
        })),
    };
  });
}

export function useRegistryCatalogSelection() {
  const searchParams = useSearchParams();
  const router = useRouter();
  const pathname = usePathname();
  const [sites, setSites] = useState<SiteInfo[]>([]);
  const [catalogLoading, setCatalogLoading] = useState(true);
  const [catalogError, setCatalogError] = useState(false);
  const fetchGeneration = useRef(0);

  const refreshCatalog = useCallback(async (): Promise<SiteInfo[]> => {
    const generation = fetchGeneration.current + 1;
    fetchGeneration.current = generation;
    try {
      const siteRows = await listSites();
      const lineRows = await listLines();
      if (fetchGeneration.current !== generation) return [];
      const nextCatalog = toCatalog(siteRows, lineRows);
      setSites(nextCatalog);
      setCatalogError(false);
      return nextCatalog;
    } catch {
      if (fetchGeneration.current !== generation) return [];
      setCatalogError(true);
      return [];
    } finally {
      if (fetchGeneration.current === generation) setCatalogLoading(false);
    }
  }, []);

  useEffect(() => {
    void refreshCatalog();
  }, [refreshCatalog]);

  const rawSite = searchParams.get("siteId");
  const rawLine = searchParams.get("lineId");
  const navCatalog = catalogForNavigation(sites);
  const selection = resolveCatalogSelection(pathname, rawSite, rawLine, navCatalog);
  const site = navCatalog.find((entry) => entry.id === selection.siteId);
  const line = site?.lines.find((entry) => entry.id === selection.lineId);
  const hasValidLineSelection = Boolean(site && line);
  const preserveUrl = catalogError && Boolean(rawSite && rawLine);

  useEffect(() => {
    if (catalogLoading || preserveUrl) return;
    if (!shouldSyncSiteLineUrl(pathname, rawSite, rawLine)) return;
    if (!hasValidLineSelection) {
      if (navCatalog.length === 0) return;
      if (!rawSite && !rawLine) return;
    }
    if (rawSite === selection.siteId && rawLine === selection.lineId) return;
    const params = new URLSearchParams(searchParams.toString());
    params.set("siteId", selection.siteId);
    params.set("lineId", selection.lineId);
    router.replace(`${pathname}?${params.toString()}`);
  }, [
    catalogLoading,
    preserveUrl,
    hasValidLineSelection,
    navCatalog.length,
    rawSite,
    rawLine,
    selection.siteId,
    selection.lineId,
    router,
    searchParams,
    pathname,
  ]);

  const replaceSelection = (
    siteId: string,
    lineId: string,
    catalogOverride?: SiteInfo[],
  ) => {
    const nav = catalogForNavigation(catalogOverride ?? sites);
    const next = resolveSelection(siteId, lineId, nav);
    const params = new URLSearchParams(searchParams.toString());
    params.set("siteId", next.siteId);
    params.set("lineId", next.lineId);
    router.replace(`${pathname}?${params.toString()}`);
  };

  const clearSelection = () => {
    const params = new URLSearchParams(searchParams.toString());
    params.delete("siteId");
    params.delete("lineId");
    const qs = params.toString();
    router.replace(qs ? `${pathname}?${qs}` : pathname);
  };

  const advanceAfterScopeDelete = async () => {
    const fresh = await refreshCatalog();
    const nav = catalogForNavigation(fresh);
    if (nav.length === 0) {
      clearSelection();
      return;
    }
    const next = resolveSelection(selection.siteId, selection.lineId, nav);
    replaceSelection(next.siteId, next.lineId, fresh);
  };

  const patchSiteEntityLabels = useCallback((siteId: string, siteLabel: string, lineLabel: string) => {
    setSites((current) =>
      current.map((site) => (site.id === siteId ? { ...site, siteLabel, lineLabel } : site)),
    );
  }, []);

  return {
    selection: selection as Selection,
    sites,
    catalog: navCatalog,
    catalogLoading,
    catalogError,
    hasValidLineSelection,
    refreshCatalog,
    replaceSelection,
    clearSelection,
    advanceAfterScopeDelete,
    patchSiteEntityLabels,
  };
}
