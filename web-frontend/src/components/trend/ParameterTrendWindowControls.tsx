"use client";

import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { TREND_INTERVAL_OPTIONS, type TrendIntervalToken } from "@/lib/trendInterval";

export function ParameterTrendWindowControls({
  fromLocal,
  toLocal,
  interval,
  onFrom,
  onTo,
  onInterval,
}: {
  fromLocal: string;
  toLocal: string;
  interval: TrendIntervalToken;
  onFrom: (value: string) => void;
  onTo: (value: string) => void;
  onInterval: (value: TrendIntervalToken) => void;
}) {
  return (
    <div className="grid gap-3 sm:grid-cols-3">
      <div className="flex flex-col gap-1">
        <Label className="text-xs font-medium text-muted-foreground">From</Label>
        <Input type="datetime-local" value={fromLocal} onChange={(e) => onFrom(e.target.value)} />
      </div>
      <div className="flex flex-col gap-1">
        <Label className="text-xs font-medium text-muted-foreground">To</Label>
        <Input type="datetime-local" value={toLocal} onChange={(e) => onTo(e.target.value)} />
      </div>
      <div className="flex flex-col gap-1">
        <Label className="text-xs font-medium text-muted-foreground">Interval</Label>
        <select
          className="flex h-9 w-full rounded-sm border border-border bg-background px-2 text-sm text-foreground"
          value={interval}
          onChange={(e) => onInterval(e.target.value as TrendIntervalToken)}
        >
          {TREND_INTERVAL_OPTIONS.map((opt) => (
            <option key={opt.value} value={opt.value}>
              {opt.label}
            </option>
          ))}
        </select>
      </div>
    </div>
  );
}