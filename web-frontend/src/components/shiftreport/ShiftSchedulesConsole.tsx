"use client";

import { ShiftManualRunDialog } from "@/components/shiftreport/ShiftManualRunDialog";
import { useShiftReportConsole } from "@/components/shiftreport/ShiftReportContext";
import { ShiftRecipientList } from "@/components/shiftreport/ShiftRecipientList";
import { ShiftScheduleForm } from "@/components/shiftreport/ShiftScheduleForm";
import { ShiftSchedulePanel } from "@/components/shiftreport/ShiftSchedulePanel";
import { Button } from "@/components/ui/button";

export function ShiftSchedulesConsole() {
  const ctx = useShiftReportConsole();

  const openManualRun = () => {
    if (!ctx.selectedSchedule || ctx.runDisabled) return;
    ctx.setManualRunSnapshot({
      schedule: ctx.selectedSchedule,
      siteTimezone: ctx.siteTimezone,
      scopeKey: ctx.scopeKey,
    });
    ctx.setManualRunOpen(true);
  };

  return (
    <div className="grid gap-6 lg:grid-cols-[minmax(12rem,16rem)_1fr]">
      <ShiftSchedulePanel />
      <div className="flex flex-col gap-4">
        <ShiftScheduleForm />
        {(ctx.selectedScheduleId || ctx.pendingRecipientDrafts.length > 0) && (
          <ShiftRecipientList />
        )}
        {ctx.canAdmin && ctx.selectedSchedule ? (
          <Button
            type="button"
            disabled={ctx.runDisabled}
            onClick={openManualRun}
          >
            Run shift report now
          </Button>
        ) : null}
      </div>
      <ShiftManualRunDialog />
    </div>
  );
}