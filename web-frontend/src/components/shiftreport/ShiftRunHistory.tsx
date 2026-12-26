"use client";

import { useShiftReportConsole } from "@/components/shiftreport/ShiftReportContext";
import { ShiftRunDetailDialog } from "@/components/shiftreport/ShiftRunDetailDialog";
import { Button } from "@/components/ui/button";
import { StatusLedBadge } from "@/components/ui/status-led-badge";
import { aiStatusTone, runStatusTone } from "@/lib/shiftReportStatus";
import { formatWindowInSiteZone } from "@/lib/shiftReportTime";

export function ShiftRunHistory() {
  const ctx = useShiftReportConsole();

  if (!ctx.scopeReady) {
    return (
      <p className="text-sm text-muted-foreground">Select a site and line to view run history.</p>
    );
  }

  const scheduleName = (scheduleId: string) =>
    ctx.schedules.find((s) => s.id === scheduleId)?.name ?? scheduleId;

  const page = ctx.runsData;
  const items = page?.items ?? [];

  return (
    <div className="flex flex-col gap-4">
      {ctx.runsLoading ? (
        <p className="text-sm text-muted-foreground">Loading runs…</p>
      ) : items.length === 0 ? (
        <p className="text-sm text-muted-foreground">No runs for this scope yet.</p>
      ) : (
        <div className="overflow-x-auto rounded-md border border-border">
          <table className="w-full text-sm">
            <thead className="border-b border-border bg-muted/40 text-left text-compact text-muted-foreground">
              <tr>
                <th className="px-3 py-2 font-medium">Window</th>
                <th className="px-3 py-2 font-medium">Schedule</th>
                <th className="px-3 py-2 font-medium">Status</th>
                <th className="px-3 py-2 font-medium">AI</th>
                <th className="px-3 py-2 font-medium">Epoch</th>
              </tr>
            </thead>
            <tbody>
              {items.map((row) => {
                const matched = ctx.schedules.find((s) => s.id === row.scheduleId);
                const tz = matched?.timezone || ctx.siteTimezone;
                const window = formatWindowInSiteZone(
                  row.shiftWindowStart,
                  row.shiftWindowEnd,
                  tz,
                );
                return (
                  <tr
                    key={row.id}
                    className="border-b border-border hover:bg-accent/40"
                  >
                    <td className="px-3 py-2">
                      <button
                        type="button"
                        className="text-left text-cyan-400 hover:underline"
                        onClick={() => ctx.setRunDetailId(row.id)}
                      >
                        <span className="block font-mono text-xs">{window.label}</span>
                        <span className="text-xs text-muted-foreground">{window.caption}</span>
                      </button>
                    </td>
                    <td className="px-3 py-2 font-mono text-xs">
                      {matched ? matched.name : scheduleName(row.scheduleId)}
                    </td>
                    <td className="px-3 py-2">
                      <StatusLedBadge tone={runStatusTone(row.status)}>{row.status}</StatusLedBadge>
                    </td>
                    <td className="px-3 py-2">
                      <StatusLedBadge tone={aiStatusTone(row.aiStatus)}>
                        {row.aiStatus}
                      </StatusLedBadge>
                    </td>
                    <td className="px-3 py-2 font-mono text-xs">{row.claimEpoch}</td>
                  </tr>
                );
              })}
            </tbody>
          </table>
        </div>
      )}
      {page && page.totalPages > 1 ? (
        <div className="flex items-center gap-2">
          <Button
            type="button"
            size="sm"
            variant="secondary"
            disabled={ctx.runsPage <= 0}
            onClick={() => ctx.setRunsPage((p) => Math.max(0, p - 1))}
          >
            Previous
          </Button>
          <span className="text-sm text-muted-foreground">
            Page {page.page + 1} / {page.totalPages}
          </span>
          <Button
            type="button"
            size="sm"
            variant="secondary"
            disabled={ctx.runsPage + 1 >= page.totalPages}
            onClick={() => ctx.setRunsPage((p) => p + 1)}
          >
            Next
          </Button>
        </div>
      ) : null}
      <ShiftRunDetailDialog />
    </div>
  );
}