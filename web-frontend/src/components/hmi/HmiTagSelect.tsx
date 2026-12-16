"use client";

import { Label } from "@/components/ui/label";
import { cn } from "@/lib/utils";

export type HmiTagOption = {
  tagCode: string;
  description: string;
};

export function HmiTagSelect({
  label,
  value,
  tags,
  disabled,
  allowEmpty = false,
  className,
  onChange,
}: {
  label?: string;
  value: string;
  tags: HmiTagOption[];
  disabled: boolean;
  allowEmpty?: boolean;
  className?: string;
  onChange: (next: string) => void;
}) {
  const byCode = new Map<string, HmiTagOption>();
  for (const tag of tags) {
    if (tag.tagCode) byCode.set(tag.tagCode, tag);
  }
  if (value && !byCode.has(value)) {
    byCode.set(value, { tagCode: value, description: "" });
  }
  const options = [...byCode.values()].sort((a, b) => a.tagCode.localeCompare(b.tagCode));

  return (
    <div>
      {label ? <Label className="text-xs">{label}</Label> : null}
      <select
        aria-label={label ?? "tagCode"}
        disabled={disabled}
        className={cn(
          "w-full rounded border border-border bg-card px-2 py-1 font-mono text-sm text-foreground",
          className,
        )}
        value={allowEmpty || options.some((t) => t.tagCode === value) ? value : ""}
        onChange={(e) => onChange(e.target.value)}
      >
        {allowEmpty ? <option value="">None</option> : null}
        {options.length === 0 && !allowEmpty ? <option value="">No tags</option> : null}
        {options.map((tag) => (
          <option key={tag.tagCode} value={tag.tagCode}>
            {tag.description ? `${tag.tagCode} — ${tag.description}` : tag.tagCode}
          </option>
        ))}
      </select>
    </div>
  );
}
