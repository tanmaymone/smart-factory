"use client";

import {
  Select,
  SelectContent,
  SelectItem,
  SelectTrigger,
  SelectValue,
} from "@/components/ui/select";
import { resolveEntityLabels } from "@/lib/entityLabels";
import type { SiteInfo } from "@/lib/sites";

const COMPACT_TRIGGER =
  "h-8 w-auto max-w-[9.5rem] border-0 bg-transparent px-2 text-xs font-medium shadow-none focus:ring-0";

type Props = {
  catalog: SiteInfo[];
  siteId: string;
  lineId: string;
  onSiteChange: (siteId: string) => void;
  onLineChange: (lineId: string) => void;
};

export function SiteLineSwitcher({
  catalog,
  siteId,
  lineId,
  onSiteChange,
  onLineChange,
}: Props) {
  const site = catalog.find((entry) => entry.id === siteId) ?? catalog[0];
  const lines = site?.lines ?? [];
  const labels = resolveEntityLabels(site);
  const catalogEmpty = catalog.length === 0;
  const siteValue = catalog.some((entry) => entry.id === siteId) ? siteId : undefined;
  const lineValue = lines.some((entry) => entry.id === lineId) ? lineId : undefined;

  return (
    <div className="flex shrink-0 items-center rounded-lg border border-slate-800 bg-slate-900/80 px-1 py-0.5">
      <Select
        value={siteValue}
        onValueChange={onSiteChange}
        disabled={catalogEmpty}
      >
        <SelectTrigger aria-label={labels.siteLabel} className={COMPACT_TRIGGER}>
          <SelectValue placeholder={catalogEmpty ? "No sites" : "Site"} />
        </SelectTrigger>
        <SelectContent>
          {catalog.map((entry) => (
            <SelectItem key={entry.id} value={entry.id}>
              {entry.name}
            </SelectItem>
          ))}
        </SelectContent>
      </Select>
      <span className="px-0.5 text-slate-600">/</span>
      <Select
        value={lineValue}
        onValueChange={onLineChange}
        disabled={catalogEmpty || lines.length === 0}
      >
        <SelectTrigger aria-label={labels.lineLabel} className={COMPACT_TRIGGER}>
          <SelectValue placeholder={lines.length === 0 ? "No lines" : "Line"} />
        </SelectTrigger>
        <SelectContent>
          {lines.map((entry) => (
            <SelectItem key={entry.id} value={entry.id}>
              {entry.name}
            </SelectItem>
          ))}
        </SelectContent>
      </Select>
    </div>
  );
}