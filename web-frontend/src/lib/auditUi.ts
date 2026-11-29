export type AuditDatePreset = "24h" | "7d" | "all" | "custom";

export type AuditFilterSummary = {
  tagCode: string;
  status: string;
  actor: string;
  datePreset: AuditDatePreset;
  customFrom: string;
  customTo: string;
};

export function resolveAuditDateRange(
  preset: AuditDatePreset,
  now: Date,
  customFrom: string,
  customTo: string,
): { createdFrom?: string; createdTo?: string } {
  if (preset === "all") {
    return {};
  }
  if (preset === "24h") {
    return {
      createdFrom: new Date(now.getTime() - 24 * 60 * 60 * 1000).toISOString(),
      createdTo: now.toISOString(),
    };
  }
  if (preset === "7d") {
    return {
      createdFrom: new Date(now.getTime() - 7 * 24 * 60 * 60 * 1000).toISOString(),
      createdTo: now.toISOString(),
    };
  }
  const createdFrom = customFrom.trim()
    ? new Date(customFrom.trim()).toISOString()
    : undefined;
  const createdTo = customTo.trim()
    ? new Date(customTo.trim()).toISOString()
    : undefined;
  return { createdFrom, createdTo };
}

export function auditPaginationLabel(input: {
  page: number;
  totalPages: number;
  totalElements: number;
}): string {
  if (input.totalElements === 0) {
    return "Showing 0 entries";
  }
  const displayPage = input.page + 1;
  const pages = Math.max(input.totalPages, 1);
  return `Page ${displayPage} of ${pages}`;
}

export function auditHasPreviousPage(page: number): boolean {
  return page > 0;
}

export function auditHasNextPage(
  page: number,
  totalPages: number,
  totalElements: number,
): boolean {
  if (totalElements === 0) {
    return false;
  }
  const pages = Math.max(totalPages, 1);
  return page < pages - 1;
}

export function formatCommandValueLine(
  previousValue: string | null | undefined,
  requestedValue: string,
  appliedValue: string | null | undefined,
): string {
  const prev = previousValue?.trim() ? previousValue : "—";
  const applied = appliedValue?.trim() ? appliedValue : "—";
  return `${prev} → ${requestedValue} (${applied})`;
}

const DATE_PRESET_LABEL: Record<AuditDatePreset, string> = {
  "24h": "last 24 hours",
  "7d": "last 7 days",
  all: "all time",
  custom: "custom date range",
};

export function describeAuditActiveFilters(filters: AuditFilterSummary): string {
  const parts: string[] = [];
  if (filters.datePreset === "custom") {
    const from = filters.customFrom.trim();
    const to = filters.customTo.trim();
    if (from || to) {
      parts.push(`dates ${from || "…"} to ${to || "…"}`);
    } else {
      parts.push(DATE_PRESET_LABEL.custom);
    }
  } else {
    parts.push(DATE_PRESET_LABEL[filters.datePreset]);
  }
  if (filters.tagCode.trim()) {
    parts.push(`tag ${filters.tagCode.trim()}`);
  }
  if (filters.status) {
    parts.push(`status ${filters.status}`);
  }
  if (filters.actor.trim()) {
    parts.push(`actor matching “${filters.actor.trim()}”`);
  }
  return parts.join(" · ");
}

export function defaultAuditFilters(): AuditFilterSummary {
  return {
    tagCode: "",
    status: "",
    actor: "",
    datePreset: "7d",
    customFrom: "",
    customTo: "",
  };
}