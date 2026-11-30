"use client";

import { useCallback, useEffect, useMemo, useState } from "react";
import { LifecycleBadge } from "@/components/onboarding/LifecycleBadge";
import { RegistryScopeDeleteDialog, type ScopeDeleteTarget } from "@/components/registry/RegistryScopeDeleteDialog";
import { Button } from "@/components/ui/button";
import { listLines, listSites, updateLine, updateSite } from "@/lib/registryApi";
import type { LineResponse, RegistryLifecycle, SiteResponse } from "@/lib/types";

type Row =
  | { kind: "site"; site: SiteResponse }
  | { kind: "line"; site: SiteResponse; line: LineResponse };

export function RegistrySitesLinesPanel({
  canWrite,
  onCatalogChange,
}: {
  canWrite: boolean;
  onCatalogChange: () => void | Promise<void>;
}) {
  const [sites, setSites] = useState<SiteResponse[]>([]);
  const [lines, setLines] = useState<LineResponse[]>([]);
  const [loading, setLoading] = useState(true);
  const [deleteOpen, setDeleteOpen] = useState(false);
  const [deleteTarget, setDeleteTarget] = useState<ScopeDeleteTarget | null>(null);

  const load = useCallback(async () => {
    setLoading(true);
    try {
      const [siteRows, lineRows] = await Promise.all([listSites(), listLines()]);
      setSites(siteRows);
      setLines(lineRows);
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => {
    void load();
  }, [load]);

  const rows = useMemo(() => {
    const out: Row[] = [];
    for (const site of sites) {
      out.push({ kind: "site", site });
      for (const line of lines.filter((entry) => entry.siteCode === site.siteCode)) {
        out.push({ kind: "line", site, line });
      }
    }
    return out;
  }, [sites, lines]);

  const setLifecycle = async (
    scope: "site" | "line",
    site: SiteResponse,
    line: LineResponse | null,
    lifecycle: RegistryLifecycle,
  ) => {
    if (scope === "site") {
      await updateSite(site.siteCode, {
        name: site.name,
        timezone: site.timezone,
        lifecycle,
      });
    } else if (line) {
      await updateLine(site.siteCode, line.lineCode, { name: line.name, lifecycle });
    }
    await load();
    await onCatalogChange();
  };

  const openDelete = (target: ScopeDeleteTarget) => {
    setDeleteTarget(target);
    setDeleteOpen(true);
  };

  if (loading) {
    return <p className="text-sm text-muted-foreground">Loading sites and lines…</p>;
  }

  return (
  <section className="rounded-md border border-border bg-card/40 p-3">
      <div className="mb-2 flex items-center justify-between gap-2">
        <h2 className="text-sm font-medium text-foreground">Sites &amp; lines</h2>
        <Button type="button" variant="secondary" size="sm" onClick={() => void load()}>
          Refresh
        </Button>
      </div>
      {rows.length === 0 ? (
        <p className="text-sm text-muted-foreground">No sites registered yet.</p>
      ) : (
        <ul className="divide-y divide-border text-sm">
          {rows.map((row) =>
            row.kind === "site" ? (
              <li key={`site-${row.site.siteCode}`} className="flex flex-wrap items-center gap-2 py-2">
                <span className="font-mono tabular-nums text-foreground">{row.site.siteCode}</span>
                <span className="text-muted-foreground">·</span>
                <span className="text-secondary-foreground">{row.site.name}</span>
                <LifecycleBadge lifecycle={row.site.lifecycle} />
                {canWrite ? (
                  <span className="ml-auto flex flex-wrap gap-1">
                    <Button
                      type="button"
                      variant="ghost"
                      size="sm"
                      className="h-7 text-compact"
                      onClick={() => void setLifecycle("site", row.site, null, "DRAFT")}
                    >
                      Demote to draft
                    </Button>
                    <Button
                      type="button"
                      variant="ghost"
                      size="sm"
                      className="h-7 text-compact"
                      onClick={() => void setLifecycle("site", row.site, null, "ARCHIVED")}
                    >
                      Archive
                    </Button>
                    <Button
                      type="button"
                      variant="ghost"
                      size="sm"
                      className="h-7 text-compact text-rose-400"
                      onClick={() => openDelete({ kind: "site", siteCode: row.site.siteCode })}
                    >
                      Delete
                    </Button>
                  </span>
                ) : null}
              </li>
            ) : (
              <li
                key={`line-${row.line.siteCode}-${row.line.lineCode}`}
                className="flex flex-wrap items-center gap-2 py-2 pl-4"
              >
                <span className="font-mono tabular-nums text-foreground">{row.line.lineCode}</span>
                <span className="text-muted-foreground">·</span>
                <span className="text-muted-foreground">{row.line.name}</span>
                <LifecycleBadge lifecycle={row.line.lifecycle} />
                {canWrite ? (
                  <span className="ml-auto flex flex-wrap gap-1">
                    <Button
                      type="button"
                      variant="ghost"
                      size="sm"
                      className="h-7 text-compact"
                      onClick={() => void setLifecycle("line", row.site, row.line, "DRAFT")}
                    >
                      Demote to draft
                    </Button>
                    <Button
                      type="button"
                      variant="ghost"
                      size="sm"
                      className="h-7 text-compact"
                      onClick={() => void setLifecycle("line", row.site, row.line, "ARCHIVED")}
                    >
                      Archive
                    </Button>
                    <Button
                      type="button"
                      variant="ghost"
                      size="sm"
                      className="h-7 text-compact text-rose-400"
                      onClick={() =>
                        openDelete({
                          kind: "line",
                          siteCode: row.site.siteCode,
                          lineCode: row.line.lineCode,
                        })
                      }
                    >
                      Delete
                    </Button>
                  </span>
                ) : null}
              </li>
            ),
          )}
        </ul>
      )}
      <RegistryScopeDeleteDialog
        open={deleteOpen}
        target={deleteTarget}
        onOpenChange={setDeleteOpen}
        onDeleted={async () => {
          await load();
          await onCatalogChange();
        }}
      />
    </section>
  );
}