"use client";

import type { AuditDatePreset } from "@/lib/auditUi";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import {
  Select,
  SelectContent,
  SelectItem,
  SelectTrigger,
  SelectValue,
} from "@/components/ui/select";
import { COMMAND_ORIGIN_TYPES, COMMAND_STATUSES } from "@/lib/types";
import { auditOriginLabel } from "@/lib/auditUi";

export function AuditFilters({
  tagCode,
  status,
  originType,
  actor,
  datePreset,
  customFrom,
  customTo,
  onTagCodeChange,
  onStatusChange,
  onOriginTypeChange,
  onActorChange,
  onDatePresetChange,
  onCustomFromChange,
  onCustomToChange,
}: {
  tagCode: string;
  status: string;
  originType: string;
  actor: string;
  datePreset: AuditDatePreset;
  customFrom: string;
  customTo: string;
  onTagCodeChange: (value: string) => void;
  onStatusChange: (value: string) => void;
  onOriginTypeChange: (value: string) => void;
  onActorChange: (value: string) => void;
  onDatePresetChange: (value: AuditDatePreset) => void;
  onCustomFromChange: (value: string) => void;
  onCustomToChange: (value: string) => void;
}) {
  return (
    <div className="flex flex-col gap-3 rounded-lg border border-border bg-card/80 px-4 py-3">
      <div className="flex flex-wrap items-end gap-3">
        <div className="flex min-w-[11rem] flex-col gap-1.5">
          <Label>Date range</Label>
          <Select
            value={datePreset}
            onValueChange={(value) => onDatePresetChange(value as AuditDatePreset)}
          >
            <SelectTrigger>
              <SelectValue />
            </SelectTrigger>
            <SelectContent>
              <SelectItem value="24h">Last 24 hours</SelectItem>
              <SelectItem value="7d">Last 7 days</SelectItem>
              <SelectItem value="all">All time</SelectItem>
              <SelectItem value="custom">Custom</SelectItem>
            </SelectContent>
          </Select>
        </div>
        {datePreset === "custom" ? (
          <>
            <div className="flex min-w-[12rem] flex-col gap-1.5">
              <Label htmlFor="audit-from">From</Label>
              <Input
                id="audit-from"
                type="datetime-local"
                className="font-mono"
                value={customFrom}
                onChange={(event) => onCustomFromChange(event.target.value)}
              />
            </div>
            <div className="flex min-w-[12rem] flex-col gap-1.5">
              <Label htmlFor="audit-to">To</Label>
              <Input
                id="audit-to"
                type="datetime-local"
                className="font-mono"
                value={customTo}
                onChange={(event) => onCustomToChange(event.target.value)}
              />
            </div>
          </>
        ) : null}
      </div>
      <div className="flex flex-wrap items-end gap-3">
        <div className="flex min-w-[10rem] flex-col gap-1.5">
          <Label htmlFor="audit-tag">Tag code</Label>
          <Input
            id="audit-tag"
            className="font-mono"
            value={tagCode}
            onChange={(event) => onTagCodeChange(event.target.value)}
            placeholder="VALVE_101_POS"
          />
        </div>
        <div className="flex min-w-[12rem] flex-col gap-1.5">
          <Label>Status</Label>
          <Select
            value={status || "ALL"}
            onValueChange={(value) => onStatusChange(value === "ALL" ? "" : value)}
          >
            <SelectTrigger>
              <SelectValue placeholder="All statuses" />
            </SelectTrigger>
            <SelectContent>
              <SelectItem value="ALL">All statuses</SelectItem>
              {COMMAND_STATUSES.map((item) => (
                <SelectItem key={item} value={item}>
                  {item}
                </SelectItem>
              ))}
            </SelectContent>
          </Select>
        </div>
        <div className="flex min-w-[12rem] flex-col gap-1.5">
          <Label>Origin</Label>
          <Select
            value={originType || "ALL"}
            onValueChange={(value) => onOriginTypeChange(value === "ALL" ? "" : value)}
          >
            <SelectTrigger>
              <SelectValue placeholder="All origins" />
            </SelectTrigger>
            <SelectContent>
              <SelectItem value="ALL">All origins</SelectItem>
              {COMMAND_ORIGIN_TYPES.map((item) => (
                <SelectItem key={item} value={item}>
                  {auditOriginLabel(item)}
                </SelectItem>
              ))}
            </SelectContent>
          </Select>
        </div>
        <div className="flex min-w-[12rem] flex-col gap-1.5">
          <Label htmlFor="audit-actor">Actor</Label>
          <Input
            id="audit-actor"
            className="font-mono"
            value={actor}
            onChange={(event) => onActorChange(event.target.value)}
            placeholder="operator@factory.com"
          />
        </div>
      </div>
    </div>
  );
}