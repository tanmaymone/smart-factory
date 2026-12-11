"use client";

import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import {
  logbookAllLinesInSiteLabel,
  logbookSelectedLineLabel,
  resolveEntityLabels,
  type ResolvedEntityLabels,
} from "@/lib/entityLabels";

export type WindowPreset = "12h" | "24h" | "7d" | "custom";
export type FeedFilter = "all" | "attention" | "quiet";

export function LogbookMonitorToolbar(props: {
  entityLabels?: ResolvedEntityLabels;
  allLines: boolean;
  onAllLines: (v: boolean) => void;
  preset: WindowPreset;
  onPreset: (v: WindowPreset) => void;
  customFrom: string;
  customTo: string;
  onCustomFrom: (v: string) => void;
  onCustomTo: (v: string) => void;
  tab: FeedFilter;
  onTab: (v: FeedFilter) => void;
  area: string;
  areas: string[];
  onArea: (v: string) => void;
  search: string;
  onSearch: (v: string) => void;
  onRefresh: () => void;
  showFilters?: boolean;
}) {
  const showFilters = props.showFilters !== false;
  const labels = props.entityLabels ?? resolveEntityLabels(null);
  return (
    <div className="flex flex-col gap-2 rounded-md border border-border bg-card p-3">
      <div className="flex flex-wrap gap-2">
        <Button
          type="button"
          size="sm"
          variant={props.allLines ? "secondary" : "default"}
          onClick={() => props.onAllLines(false)}
        >
          {logbookSelectedLineLabel(labels)}
        </Button>
        <Button
          type="button"
          size="sm"
          variant={props.allLines ? "default" : "secondary"}
          onClick={() => props.onAllLines(true)}
        >
          {logbookAllLinesInSiteLabel(labels)}
        </Button>
        {(["12h", "24h", "7d", "custom"] as const).map((p) => (
          <Button
            key={p}
            type="button"
            size="sm"
            variant={props.preset === p ? "default" : "secondary"}
            onClick={() => props.onPreset(p)}
          >
            {p}
          </Button>
        ))}
        <Button type="button" size="sm" variant="secondary" onClick={props.onRefresh}>
          Refresh
        </Button>
      </div>
      {props.preset === "custom" ? (
        <div className="flex flex-wrap gap-2">
          <Input type="datetime-local" value={props.customFrom} onChange={(e) => props.onCustomFrom(e.target.value)} />
          <Input type="datetime-local" value={props.customTo} onChange={(e) => props.onCustomTo(e.target.value)} />
        </div>
      ) : null}
      {showFilters ? (
      <div className="flex flex-wrap gap-2">
        {(["all", "attention", "quiet"] as const).map((t) => (
          <Button
            key={t}
            type="button"
            size="sm"
            variant={props.tab === t ? "default" : "secondary"}
            onClick={() => props.onTab(t)}
          >
            {t === "all" ? "All" : t === "attention" ? "Attention" : "Quiet"}
          </Button>
        ))}
        <select
          className="h-9 rounded-md border border-border bg-background px-2 text-sm"
          value={props.area}
          onChange={(e) => props.onArea(e.target.value)}
        >
          <option value="">All areas</option>
          {props.areas.map((a) => (
            <option key={a} value={a}>
              {a}
            </option>
          ))}
        </select>
        <Input
          className="max-w-xs"
          placeholder="Search equipment or parameter"
          value={props.search}
          onChange={(e) => props.onSearch(e.target.value)}
        />
      </div>
      ) : null}
    </div>
  );
}