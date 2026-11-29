"use client";

import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { formatTimestamp, formatValue } from "@/lib/format";
import type { LatestTagState } from "@/lib/types";
import { cn } from "@/lib/utils";

export function AlarmBanner({
  alarms,
  onJumpToTag,
}: {
  alarms: LatestTagState[];
  onJumpToTag?: (tagCode: string) => void;
}) {
  if (alarms.length === 0) {
    return (
      <div className="flex items-center gap-2 rounded-lg border border-slate-800 bg-slate-900 px-4 py-2 text-sm text-slate-400">
        <Badge variant="slate" className="font-mono tabular-nums">
          0
        </Badge>
        <span>
          Active Alarms — <span className="text-emerald-400/90">All tags within bounds</span>
        </span>
      </div>
    );
  }

  return (
    <Card>
      <CardHeader className="flex-row items-center justify-between">
        <CardTitle>Active Alarms</CardTitle>
        <Badge variant="rose" className="glow-red font-mono tabular-nums">
          {alarms.length}
        </Badge>
      </CardHeader>
      <CardContent className="space-y-2">
        {alarms.map((alarm) => {
          const critical = alarm.severity === "CRITICAL";
          return (
            <div
              key={alarm.tagCode}
              className={cn(
                "flex flex-wrap items-center justify-between gap-2 rounded-md border border-slate-800 bg-slate-950/60 px-3 py-2 border-l-4",
                critical ? "border-l-rose-500 glow-red border-rose-500/40" : "border-l-amber-500",
              )}
            >
              <div className="flex flex-wrap items-center gap-2">
                <span className="mono font-mono text-sm tabular-nums text-slate-100">
                  {alarm.tagCode}
                </span>
                <Badge variant={critical ? "rose" : "amber"}>{alarm.severity}</Badge>
                {alarm.direction ? (
                  <Badge variant="slate">{alarm.direction}</Badge>
                ) : null}
                {alarm.alarmFrozen ? <Badge variant="amber">Frozen</Badge> : null}
              </div>
              <div className="flex flex-wrap items-center gap-3 text-sm text-slate-400">
                <span className="mono font-mono tabular-nums text-cyan-400">
                  {formatValue(alarm.alarmValue ?? alarm.value, "")}
                </span>
                <span className="mono font-mono tabular-nums">
                  {formatTimestamp(alarm.alarmTimestamp ?? alarm.timestamp)}
                </span>
                {onJumpToTag ? (
                  <Button
                    type="button"
                    size="sm"
                    variant="secondary"
                    onClick={() => onJumpToTag(alarm.tagCode)}
                  >
                    Jump to tag
                  </Button>
                ) : null}
              </div>
            </div>
          );
        })}
      </CardContent>
    </Card>
  );
}