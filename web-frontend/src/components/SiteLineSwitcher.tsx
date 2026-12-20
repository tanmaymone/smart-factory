"use client";

import {
  Select,
  SelectContent,
  SelectItem,
  SelectTrigger,
  SelectValue,
} from "@/components/ui/select";
import {
  resolveEntityLabels,
  switcherNoLinesPlaceholder,
  switcherNoSitesPlaceholder,
} from "@/lib/entityLabels";
import { InfoDisclosure } from "@/components/help/InfoDisclosure";
import type { SiteInfo } from "@/lib/sites";

const COMPACT_TRIGGER =
  "h-8 w-full whitespace-nowrap rounded-lg border border-border bg-card/80 px-2.5 text-sm font-medium shadow-none sm:w-auto sm:shrink-0 sm:px-2";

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
    <div className="flex min-w-0 basis-full flex-col gap-2 sm:basis-auto sm:flex-row sm:items-center sm:gap-1.5">
      <InfoDisclosure
        termId="shell.site-line"
        labels={{ siteLabel: labels.siteLabel, lineLabel: labels.lineLabel }}
        className="hidden sm:inline-flex"
      />
      <Select
        value={siteValue}
        onValueChange={onSiteChange}
        disabled={catalogEmpty}
      >
        <SelectTrigger aria-label={labels.siteLabel} className={COMPACT_TRIGGER}>
          <SelectValue
            placeholder={catalogEmpty ? switcherNoSitesPlaceholder(labels) : labels.siteLabel}
          />
        </SelectTrigger>
        <SelectContent>
          {catalog.map((entry) => (
            <SelectItem key={entry.id} value={entry.id}>
              {entry.name}
            </SelectItem>
          ))}
        </SelectContent>
      </Select>
      <span className="hidden px-0.5 text-muted-foreground sm:inline">/</span>
      <Select
        value={lineValue}
        onValueChange={onLineChange}
        disabled={catalogEmpty || lines.length === 0}
      >
        <SelectTrigger aria-label={labels.lineLabel} className={COMPACT_TRIGGER}>
          <SelectValue
            placeholder={lines.length === 0 ? switcherNoLinesPlaceholder(labels) : labels.lineLabel}
          />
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