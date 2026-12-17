"use client";

import { Button } from "@/components/ui/button";
import { StatusLedBadge } from "@/components/ui/status-led-badge";
import { useShiftReportConsole } from "@/components/shiftreport/ShiftReportContext";
import { cn } from "@/lib/utils";

export function ShiftSchedulePanel() {
  const ctx = useShiftReportConsole();
  const switchingDisabled = ctx.submitting;

  if (!ctx.scopeReady) {
    return (
      <p className="text-sm text-muted-foreground">
        Select a site and line to manage shift report schedules.
      </p>
    );
  }

  return (
    <div className="flex flex-col gap-3">
      <div className="flex items-center justify-between gap-2">
        <h2 className="font-display text-sm font-semibold uppercase tracking-wide text-foreground">
          Schedules
        </h2>
        {ctx.canAdmin ? (
          <Button
            type="button"
            size="sm"
            variant="secondary"
            disabled={switchingDisabled || ctx.mutationsDisabled}
            onClick={() => ctx.setSelectedScheduleId(null)}
          >
            New schedule
          </Button>
        ) : null}
      </div>
      {ctx.schedulesLoading ? (
        <p className="text-sm text-muted-foreground">Loading schedules…</p>
      ) : ctx.schedules.length === 0 ? (
        <p className="text-sm text-muted-foreground">No schedules for this scope yet.</p>
      ) : (
        <ul className="flex flex-col gap-1">
          {ctx.schedules.map((row) => {
            const active = row.id === ctx.selectedScheduleId;
            return (
              <li key={row.id}>
                <button
                  type="button"
                  disabled={switchingDisabled}
                  onClick={() => ctx.setSelectedScheduleId(row.id)}
                  className={cn(
                    "flex w-full items-center justify-between gap-2 rounded-md border px-3 py-2 text-left text-sm",
                    active
                      ? "border-border-emphasis bg-muted text-foreground"
                      : "border-border text-muted-foreground hover:bg-accent hover:text-foreground",
                  )}
                >
                  <span className="truncate font-medium">{row.name}</span>
                  <StatusLedBadge tone={row.enabled ? "good" : "idle"}>
                    {row.enabled ? "Enabled" : "Disabled"}
                  </StatusLedBadge>
                </button>
              </li>
            );
          })}
        </ul>
      )}
    </div>
  );
}