"use client";

import { useEffect, useMemo, useState } from "react";
import { useShiftReportConsole } from "@/components/shiftreport/ShiftReportContext";
import {
  drainPendingRecipients,
  saveScheduleCreate,
  saveScheduleUpdate,
  type ScheduleFormFields,
} from "@/components/shiftreport/shiftScheduleFormActions";
import { Button } from "@/components/ui/button";
import { Checkbox } from "@/components/ui/checkbox";
import { Input } from "@/components/ui/input";
import { CommandButtonWithInfo } from "@/components/help/CommandButtonWithInfo";
import { InfoDisclosure } from "@/components/help/InfoDisclosure";
import { LabelWithInfo } from "@/components/help/LabelWithInfo";
import { Label } from "@/components/ui/label";
import { deleteShiftSchedule, ShiftReportApiError } from "@/lib/shiftReportApi";
import {
  equalNormalizedLocalTimes,
  siteClockCaption,
  weekdayMaskFromSelection,
  weekdaySelectionFromMask,
} from "@/lib/shiftReportTime";

const DEFAULT_MASK = 127;

function fieldsFromSchedule(s: {
  name: string;
  localStart: string;
  localEnd: string;
  weekdayMask: number;
  enabled: boolean;
}): ScheduleFormFields {
  return {
    name: s.name,
    localStart: s.localStart,
    localEnd: s.localEnd,
    weekdayMask: s.weekdayMask,
    enabled: s.enabled,
  };
}

export function ShiftScheduleForm() {
  const ctx = useShiftReportConsole();
  const isCreate = !ctx.selectedScheduleId;
  const [fields, setFields] = useState<ScheduleFormFields>({
    name: "",
    localStart: "06:00",
    localEnd: "14:00",
    weekdayMask: DEFAULT_MASK,
    enabled: true,
  });
  const [baseline, setBaseline] = useState<ScheduleFormFields | null>(null);
  const [fieldErrors, setFieldErrors] = useState<Record<string, string>>({});

  useEffect(() => {
    if (ctx.selectedSchedule) {
      const next = fieldsFromSchedule(ctx.selectedSchedule);
      setFields(next);
      setBaseline(next);
    } else if (isCreate) {
      const next: ScheduleFormFields = {
        name: "",
        localStart: "06:00",
        localEnd: "14:00",
        weekdayMask: DEFAULT_MASK,
        enabled: true,
      };
      setFields(next);
      setBaseline(null);
    }
    setFieldErrors({});
  }, [ctx.selectedSchedule, isCreate]);

  const weekdays = useMemo(
    () => weekdaySelectionFromMask(fields.weekdayMask),
    [fields.weekdayMask],
  );
  const dirty = baseline ? JSON.stringify(fields) !== JSON.stringify(baseline) : true;

  const finalizeRecipientBatch = (scheduleId: string) => {
    if (ctx.scopeGenRef.current === undefined) return;
    ctx.setSuspendRecipientFetch(false);
    ctx.bumpRecipientRefresh();
  };

  const onSave = async () => {
    if (!ctx.canAdmin || ctx.mutationsDisabled || !ctx.scopeReady) return;
    setFieldErrors({});
    ctx.setBanner(null);
    if (fields.weekdayMask === 0) {
      setFieldErrors({ weekdayMask: "Select at least one weekday" });
      return;
    }
    if (equalNormalizedLocalTimes(fields.localStart, fields.localEnd)) {
      setFieldErrors({ localEnd: "End time must differ from start time" });
      return;
    }
    const startGen = ctx.scopeGenRef.current;
    const lock = ctx.beginSubmit();
    try {
      if (isCreate) {
        const pending = [...ctx.pendingRecipientDrafts];
        const created = await saveScheduleCreate({
          siteId: ctx.selection.siteId,
          lineId: ctx.selection.lineId,
          fields,
          startGen,
          scopeGenRef: ctx.scopeGenRef,
        });
        if (!created) return;
        ctx.setSchedules((rows) => [...rows, created]);
        ctx.setSelectedScheduleId(created.id, { fromCreate: true });
        setBaseline(fieldsFromSchedule(created));
        if (pending.length === 0) {
          finalizeRecipientBatch(created.id);
          return;
        }
        ctx.setSuspendRecipientFetch(true);
        await drainPendingRecipients({
          scheduleId: created.id,
          drafts: pending,
          startGen,
          scopeGenRef: ctx.scopeGenRef,
          onEachSuccess: (row, remaining) => {
            ctx.setLocalRecipients((list) => {
              const next = [...list, row];
              ctx.setRecipientsState({
                scheduleId: created.id,
                loading: false,
                enabledCount: next.filter((r) => r.enabled).length,
              });
              return next;
            });
            ctx.setPendingRecipientDrafts(remaining);
          },
          onFailure: (remaining) => {
            ctx.setPendingRecipientDrafts(remaining);
          },
        });
        if (ctx.scopeGenRef.current === startGen) finalizeRecipientBatch(created.id);
        return;
      }
      const scheduleId = ctx.selectedScheduleId;
      if (!scheduleId) return;
      if (dirty) {
        const updated = await saveScheduleUpdate({
          scheduleId,
          fields,
          startGen,
          scopeGenRef: ctx.scopeGenRef,
        });
        if (!updated) return;
        ctx.setSchedules((rows) => rows.map((r) => (r.id === updated.id ? updated : r)));
        setBaseline(fieldsFromSchedule(updated));
      }
      const pending = ctx.pendingRecipientDrafts;
      if (pending.length > 0) {
        ctx.setSuspendRecipientFetch(true);
        await drainPendingRecipients({
          scheduleId,
          drafts: pending,
          startGen,
          scopeGenRef: ctx.scopeGenRef,
          onEachSuccess: (row, remaining) => {
            ctx.setLocalRecipients((list) => [...list, row]);
            ctx.setPendingRecipientDrafts(remaining);
          },
          onFailure: (remaining) => ctx.setPendingRecipientDrafts(remaining),
        });
        if (ctx.scopeGenRef.current === startGen) finalizeRecipientBatch(scheduleId);
      }
    } catch (err) {
      if (err instanceof ShiftReportApiError) {
        if (err.body.code === "SHIFT_REPORTS_DISABLED") {
          ctx.setMutationsDisabled(true);
          ctx.setBanner(err.body.message);
        } else if (err.body.fieldErrors.length > 0) {
          const map: Record<string, string> = {};
          for (const fe of err.body.fieldErrors) map[fe.field] = fe.message;
          setFieldErrors(map);
        } else {
          ctx.setBanner(`${err.body.code}: ${err.body.message}`);
        }
      } else {
        ctx.handleApiError(err);
      }
    } finally {
      lock.end();
    }
  };

  const onDelete = async () => {
    if (!ctx.selectedScheduleId || !ctx.canAdmin) return;
    if (!window.confirm("Delete this schedule? Historical runs are retained.")) return;
    const startGen = ctx.scopeGenRef.current;
    const lock = ctx.beginSubmit();
  const id = ctx.selectedScheduleId;
    try {
      await deleteShiftSchedule(id);
      if (ctx.scopeGenRef.current !== startGen) return;
      if (ctx.selectedScheduleId === id) ctx.setSelectedScheduleId(null);
      await ctx.loadSchedules();
    } catch (err) {
      ctx.handleApiError(err);
    } finally {
      lock.end();
    }
  };

  const readOnly = !ctx.canAdmin || ctx.mutationsDisabled;
  const inputsDisabled = readOnly || ctx.submitting;

  return (
    <div className="flex flex-col gap-4 rounded-md border border-border bg-card p-4">
      <p className="flex items-center gap-1 text-xs text-muted-foreground">
        {siteClockCaption(ctx.siteTimezone)}
        <InfoDisclosure termId="shift.site-timezone" className="h-6 w-6" />
      </p>
      <p className="text-sm text-muted-foreground">
        Report sections: telemetry, commands, logbook, and recipe executions (fixed).
      </p>
      <div className="grid gap-3 sm:grid-cols-2">
        <div className="sm:col-span-2">
          <LabelWithInfo termId="shift.schedule-name" htmlFor="sr-name">
            Name
          </LabelWithInfo>
          <Input
            id="sr-name"
            value={fields.name}
            disabled={inputsDisabled}
            onChange={(e) => setFields((f) => ({ ...f, name: e.target.value }))}
          />
          {fieldErrors.name ? (
            <p className="text-xs text-rose-400">{fieldErrors.name}</p>
          ) : null}
        </div>
        <div>
          <LabelWithInfo termId="shift.shift-window" htmlFor="sr-start">
            Shift start
          </LabelWithInfo>
          <Input
            id="sr-start"
            type="time"
            value={fields.localStart.slice(0, 5)}
            disabled={inputsDisabled}
            onChange={(e) => setFields((f) => ({ ...f, localStart: e.target.value }))}
          />
        </div>
        <div>
          <LabelWithInfo termId="shift.shift-window" htmlFor="sr-end">
            Shift end
          </LabelWithInfo>
          <Input
            id="sr-end"
            type="time"
            value={fields.localEnd.slice(0, 5)}
            disabled={inputsDisabled}
            onChange={(e) => setFields((f) => ({ ...f, localEnd: e.target.value }))}
          />
          {fieldErrors.localEnd ? (
            <p className="text-xs text-rose-400">{fieldErrors.localEnd}</p>
          ) : null}
        </div>
      </div>
      <div>
        <p className="mb-2 flex items-center gap-1 text-sm font-medium text-foreground">
          Weekdays
          <InfoDisclosure termId="shift.weekdays" className="h-6 w-6" />
        </p>
        <div className="flex flex-wrap gap-3">
          {weekdays.map((on, i) => (
            <label key={i} className="flex items-center gap-2 text-sm">
              <Checkbox
                checked={on}
                disabled={inputsDisabled}
                onCheckedChange={(checked) => {
                  const next = [...weekdays];
                  next[i] = checked === true;
                  setFields((f) => ({ ...f, weekdayMask: weekdayMaskFromSelection(next) }));
                }}
              />
              {["Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun"][i]}
            </label>
          ))}
        </div>
        {fieldErrors.weekdayMask ? (
          <p className="text-xs text-rose-400">{fieldErrors.weekdayMask}</p>
        ) : null}
      </div>
      <label className="flex items-center gap-2 text-sm">
        <Checkbox
          checked={fields.enabled}
          disabled={inputsDisabled}
          onCheckedChange={(c) => setFields((f) => ({ ...f, enabled: c === true }))}
        />
        Schedule enabled
      </label>
      {ctx.canAdmin ? (
        <div className="flex flex-wrap gap-2">
          <CommandButtonWithInfo termId="shift.save-schedule">
            <Button type="button" disabled={inputsDisabled} onClick={() => void onSave()}>
              {isCreate ? "Create schedule" : "Save"}
            </Button>
          </CommandButtonWithInfo>
          {!isCreate ? (
            <CommandButtonWithInfo termId="shift.delete-schedule">
              <Button
                type="button"
                variant="danger"
                disabled={inputsDisabled}
                onClick={() => void onDelete()}
              >
                Delete
              </Button>
            </CommandButtonWithInfo>
          ) : null}
        </div>
      ) : null}
    </div>
  );
}