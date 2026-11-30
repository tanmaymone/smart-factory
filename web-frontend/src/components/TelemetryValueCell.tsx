"use client";

import { TagValueRangeBar } from "@/components/TagValueRangeBar";
import { formatValue } from "@/lib/format";

type Props = {
  value: unknown;
  unit: string;
  hasSample: boolean;
  minValue?: number | null;
  maxValue?: number | null;
  warningLow?: number | null;
  warningHigh?: number | null;
  criticalLow?: number | null;
  criticalHigh?: number | null;
};

/** Leaf cell so value ticks do not rerender the table chrome. */
export function TelemetryValueCell({
  value,
  unit,
  hasSample,
  minValue = null,
  maxValue = null,
  warningLow = null,
  warningHigh = null,
  criticalLow = null,
  criticalHigh = null,
}: Props) {
  if (!hasSample) {
    return <span className="mono font-mono tabular-nums text-muted-foreground">—</span>;
  }
  return (
    <div className="flex flex-col gap-0.5">
      <span className="mono font-mono tabular-nums text-cyan-400">
        {formatValue(value, unit)}
      </span>
      <TagValueRangeBar
        value={value}
        minValue={minValue}
        maxValue={maxValue}
        warningLow={warningLow}
        warningHigh={warningHigh}
        criticalLow={criticalLow}
        criticalHigh={criticalHigh}
      />
    </div>
  );
}