"use client";

import {
  Select,
  SelectContent,
  SelectItem,
  SelectTrigger,
  SelectValue,
} from "@/components/ui/select";
import type { HmiRuntimeScreen, HmiScreenResponse } from "@/lib/hmiTypes";

export function HmiScreenSwitcher({
  screens,
  currentScreenCode,
  onScreenCode,
  runtimeOnlyPublished,
}: {
  screens: (HmiScreenResponse | HmiRuntimeScreen)[];
  currentScreenCode: string;
  onScreenCode: (code: string) => void;
  runtimeOnlyPublished?: boolean;
}) {
  const options = screens.filter(
    (s) =>
      !runtimeOnlyPublished ||
      ("publishedVersionNumber" in s ? s.publishedVersionNumber != null : true),
  );

  if (options.length <= 1) {
    return null;
  }

  return (
    <Select value={currentScreenCode} onValueChange={onScreenCode}>
      <SelectTrigger className="w-48">
        <SelectValue placeholder="Screen" />
      </SelectTrigger>
      <SelectContent>
        {options.map((s) => (
          <SelectItem key={s.screenCode} value={s.screenCode}>
            {s.name}
          </SelectItem>
        ))}
      </SelectContent>
    </Select>
  );
}