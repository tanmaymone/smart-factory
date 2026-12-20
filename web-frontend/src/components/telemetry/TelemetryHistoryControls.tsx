"use client";

import { useEffect, useState } from "react";
import { InfoDisclosure } from "@/components/help/InfoDisclosure";
import { Button } from "@/components/ui/button";
import type { TrendPreset } from "@/lib/telemetryHistoryModel";
import { cn } from "@/lib/utils";
import {
  TREND_INTERVAL_CONTROL_OPTIONS,
  type ChartLayers,
  type TrendIntervalControl,
} from "@/lib/trendInterval";
import { plantDatetimeLocalToIso } from "@/lib/trendWindow";

const PRESETS: { id: TrendPreset; label: string }[] = [
  { id: "15m", label: "15m" },
  { id: "1h", label: "1h" },
  { id: "6h", label: "6h" },
  { id: "24h", label: "24h" },
  { id: "7d", label: "7d" },
];

const chipOn =
  "border-cyan-500/50 bg-cyan-400/10 text-foreground shadow-[inset_0_1px_0_0_rgba(255,255,255,0.04)]";
const chipOff = "border-border bg-background/40 text-muted-foreground hover:border-border-emphasis hover:text-foreground";

export function TelemetryHistoryControls({
  activePreset,
  fromLocal,
  toLocal,
  interval,
  layers,
  anomaliesOnly,
  onPreset,
  onApplyRange,
  onInterval,
  onLayers,
  onAnomaliesOnly,
  onResetZoom,
  onExport,
  zoomed,
}: {
  activePreset: TrendPreset | null;
  fromLocal: string;
  toLocal: string;
  interval: TrendIntervalControl;
  layers: ChartLayers;
  anomaliesOnly: boolean;
  onPreset: (p: TrendPreset) => void;
  onApplyRange: (from: string, to: string) => void;
  onInterval: (i: TrendIntervalControl) => void;
  onLayers: (patch: Partial<ChartLayers>) => void;
  onAnomaliesOnly: (v: boolean) => void;
  onResetZoom: () => void;
  onExport: () => void;
  zoomed: boolean;
}) {
  return (
    <div className="flex min-w-0 flex-col gap-3">
      <div className="flex flex-wrap gap-2">
        {PRESETS.map((p) => (
          <Button
            key={p.id}
            type="button"
            size="sm"
            variant="secondary"
            className={cn(activePreset === p.id && chipOn)}
            onClick={() => onPreset(p.id)}
          >
            {p.label}
          </Button>
        ))}
      </div>
      <div className="flex min-w-0 flex-wrap items-center gap-2">
        <AbsoluteRangeFields
          fromLocal={fromLocal}
          toLocal={toLocal}
          onApply={onApplyRange}
        />
        <label className="flex h-8 items-center gap-2 rounded-sm border border-border bg-background px-2 text-sm">
          <span className="flex items-center gap-1 text-compact text-muted-foreground">
            Interval
            <InfoDisclosure termId="trend.interval" className="h-5 w-5" />
          </span>
          <select
            className="h-7 max-w-[11rem] border-0 bg-transparent py-0 text-sm outline-none"
            value={interval}
            onChange={(e) => onInterval(e.target.value as TrendIntervalControl)}
            aria-label="Bucket interval"
          >
            {TREND_INTERVAL_CONTROL_OPTIONS.map((opt) => (
              <option key={opt.value} value={opt.value}>
                {opt.label}
              </option>
            ))}
          </select>
        </label>
        {zoomed ? (
          <Button type="button" size="sm" variant="secondary" onClick={onResetZoom}>
            Reset zoom
          </Button>
        ) : null}
        <Button type="button" size="sm" variant="secondary" onClick={onExport} className="shrink-0">
          Export CSV
        </Button>
      </div>
      <div className="mb-1 flex flex-wrap gap-2 border-b border-border/50 pb-3">
        <LayerChip label="Avg" on={layers.avg} onToggle={() => onLayers({ avg: !layers.avg })} />
        <LayerChip label="Min–Max" on={layers.envelope} onToggle={() => onLayers({ envelope: !layers.envelope })} />
        <LayerChip label="±1σ" on={layers.sigma} onToggle={() => onLayers({ sigma: !layers.sigma })} />
        <LayerChip label="Limits" on={layers.limits} onToggle={() => onLayers({ limits: !layers.limits })} />
        <div className="flex items-center gap-1">
          <LayerChip label="Anomalies only" on={anomaliesOnly} onToggle={() => onAnomaliesOnly(!anomaliesOnly)} />
          <InfoDisclosure termId="trend.anomalies-only" className="h-6 w-6" />
        </div>
      </div>
    </div>
  );
}

function LayerChip({ label, on, onToggle }: { label: string; on: boolean; onToggle: () => void }) {
  return (
    <button
      type="button"
      onClick={onToggle}
      className={cn(
        "rounded-sm border px-2.5 py-1.5 text-compact font-medium transition-colors",
        on ? chipOn : chipOff,
      )}
    >
      {label}
    </button>
  );
}

function AbsoluteRangeFields({
  fromLocal,
  toLocal,
  onApply,
}: {
  fromLocal: string;
  toLocal: string;
  onApply: (from: string, to: string) => void;
}) {
  const [from, setFrom] = useState(fromLocal);
  const [to, setTo] = useState(toLocal);
  const [rangeError, setRangeError] = useState<string | null>(null);

  useEffect(() => {
    setFrom(fromLocal);
    setTo(toLocal);
    setRangeError(null);
  }, [fromLocal, toLocal]);

  const fieldClass =
    "h-7 w-[13.25rem] max-h-7 appearance-none border-0 bg-transparent p-0 text-sm leading-none outline-none [&::-webkit-datetime-edit]:p-0 [&::-webkit-datetime-edit-fields-wrapper]:p-0";

  return (
    <div className="flex min-w-0 flex-wrap items-center gap-2" data-testid="range-editor">
      <InfoDisclosure termId="trend.range" className="h-6 w-6 shrink-0" />
      <label
        className="flex h-8 items-center gap-2 rounded-sm border border-border bg-background px-2 text-sm"
        htmlFor="telemetry-range-from"
      >
        <span className="text-compact text-muted-foreground">From</span>
        <input
          id="telemetry-range-from"
          type="datetime-local"
          data-testid="range-from"
          className={fieldClass}
          value={from}
          step={60}
          onChange={(e) => {
            setFrom(e.target.value);
            setRangeError(null);
          }}
        />
      </label>
      <label
        className="flex h-8 items-center gap-2 rounded-sm border border-border bg-background px-2 text-sm"
        htmlFor="telemetry-range-to"
      >
        <span className="text-compact text-muted-foreground">To</span>
        <input
          id="telemetry-range-to"
          type="datetime-local"
          data-testid="range-to"
          className={fieldClass}
          value={to}
          step={60}
          onChange={(e) => {
            setTo(e.target.value);
            setRangeError(null);
          }}
        />
      </label>
      <Button
        type="button"
        size="sm"
        className="h-8"
        data-testid="range-apply"
        onClick={() => {
          const fromIso = plantDatetimeLocalToIso(from);
          const toIso = plantDatetimeLocalToIso(to);
          if (!fromIso || !toIso) {
            setRangeError("Enter valid from and to times.");
            return;
          }
          if (Date.parse(fromIso) >= Date.parse(toIso)) {
            setRangeError("From must be before to.");
            return;
          }
          onApply(fromIso, toIso);
        }}
      >
        Apply
      </Button>
      {rangeError ? <p className="w-full text-xs text-amber-400">{rangeError}</p> : null}
    </div>
  );
}