import {
  addShiftRecipient,
  createShiftSchedule,
  updateShiftSchedule,
} from "@/lib/shiftReportApi";
import type { RecipientDraft, ShiftRecipientResponse, ShiftScheduleResponse } from "@/lib/shiftReportTypes";
import { toLocalTimeSeconds } from "@/lib/shiftReportTime";

export type ScheduleFormFields = {
  name: string;
  localStart: string;
  localEnd: string;
  weekdayMask: number;
  enabled: boolean;
};

type GenRef = { current: number };

export async function drainPendingRecipients(args: {
  scheduleId: string;
  drafts: RecipientDraft[];
  startGen: number;
  scopeGenRef: GenRef;
  onEachSuccess: (row: ShiftRecipientResponse, remaining: RecipientDraft[]) => void;
  onFailure: (remaining: RecipientDraft[]) => void;
}): Promise<boolean> {
  let queue = [...args.drafts];
  for (const draft of [...queue]) {
    if (args.scopeGenRef.current !== args.startGen) return false;
    try {
      const row = await addShiftRecipient(args.scheduleId, {
        email: draft.email.trim(),
        enabled: draft.enabled,
      });
      if (args.scopeGenRef.current !== args.startGen) return false;
      queue = queue.filter((d) => d.clientKey !== draft.clientKey);
      args.onEachSuccess(row, queue);
    } catch {
      args.onFailure(queue);
      return false;
    }
  }
  return true;
}

export function buildWriteBody(siteId: string, lineId: string, fields: ScheduleFormFields) {
  return {
    siteId: siteId.trim(),
    lineId: lineId.trim(),
    name: fields.name.trim(),
    localStart: toLocalTimeSeconds(fields.localStart),
    localEnd: toLocalTimeSeconds(fields.localEnd),
    weekdayMask: fields.weekdayMask,
    enabled: fields.enabled,
  };
}

export function buildUpdateBody(fields: ScheduleFormFields) {
  return {
    name: fields.name.trim(),
    localStart: toLocalTimeSeconds(fields.localStart),
    localEnd: toLocalTimeSeconds(fields.localEnd),
    weekdayMask: fields.weekdayMask,
    enabled: fields.enabled,
  };
}

export async function saveScheduleCreate(args: {
  siteId: string;
  lineId: string;
  fields: ScheduleFormFields;
  startGen: number;
  scopeGenRef: GenRef;
}): Promise<ShiftScheduleResponse | null> {
  const created = await createShiftSchedule(buildWriteBody(args.siteId, args.lineId, args.fields));
  if (args.scopeGenRef.current !== args.startGen) return null;
  return created;
}

export async function saveScheduleUpdate(args: {
  scheduleId: string;
  fields: ScheduleFormFields;
  startGen: number;
  scopeGenRef: GenRef;
}): Promise<ShiftScheduleResponse | null> {
  const updated = await updateShiftSchedule(args.scheduleId, buildUpdateBody(args.fields));
  if (args.scopeGenRef.current !== args.startGen) return null;
  return updated;
}