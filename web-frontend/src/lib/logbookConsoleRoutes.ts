import { normalizeId } from "@/lib/sites";

export type LogbookWorkspace = "operations" | "setup";

const OPERATIONS_PATHS = new Set([
  "/logbook/monitor",
  "/logbook/timeline",
  "/logbook/approvals",
  "/logbook/reports",
  "/logbook/export",
]);

const SETUP_PATHS = new Set([
  "/logbook/catalog",
  "/logbook/qr",
  "/logbook/field-access",
  "/logbook/assignments",
  "/logbook/reports/formats",
]);

export function logbookWorkspaceForPath(pathname: string): LogbookWorkspace | null {
  if (pathname === "/logbook/reports/formats" || pathname.startsWith("/logbook/reports/formats/")) {
    return "setup";
  }
  if (OPERATIONS_PATHS.has(pathname) || pathname.startsWith("/logbook/export/")) {
    return "operations";
  }
  if (SETUP_PATHS.has(pathname)) {
    return "setup";
  }
  return null;
}

export function isLogbookOperationsPath(pathname: string): boolean {
  return logbookWorkspaceForPath(pathname) === "operations";
}

export function isLogbookSetupPath(pathname: string): boolean {
  return logbookWorkspaceForPath(pathname) === "setup";
}

export function buildLogbookHref(
  path: string,
  searchParams: URLSearchParams | { get: (key: string) => string | null },
): string {
  const siteId = normalizeId(searchParams.get("siteId"));
  const lineId = normalizeId(searchParams.get("lineId"));
  const qs = siteId && lineId ? `?siteId=${encodeURIComponent(siteId)}&lineId=${encodeURIComponent(lineId)}` : "";
  return `${path}${qs}`;
}

export const LOGBOOK_OPERATIONS_TABS = [
  { href: "/logbook/monitor", label: "Monitor" },
  { href: "/logbook/timeline", label: "Shift timeline" },
  { href: "/logbook/approvals", label: "Approvals", approverOnly: true },
  {
    href: "/logbook/reports",
    label: "Reports & Export",
    match: ["/logbook/reports", "/logbook/export"],
  },
] as const;

export const LOGBOOK_REPORTS_SUB_TABS = [
  { href: "/logbook/reports", label: "Area reports" },
  { href: "/logbook/export", label: "Export CSV", adminOnly: true },
] as const;

export const LOGBOOK_SETUP_TABS = [
  {
    href: "/logbook/catalog",
    label: "Catalog & QR",
    match: ["/logbook/catalog", "/logbook/qr"],
  },
  {
    href: "/logbook/field-access",
    label: "Field Team",
    match: ["/logbook/field-access", "/logbook/assignments"],
  },
  { href: "/logbook/reports/formats", label: "Report formats" },
] as const;

export const LOGBOOK_CATALOG_QR_SUB = [
  { href: "/logbook/catalog", label: "Catalog" },
  { href: "/logbook/qr", label: "QR assets" },
] as const;

export const LOGBOOK_FIELD_TEAM_SUB = [
  { href: "/logbook/field-access", label: "Field access" },
  { href: "/logbook/assignments", label: "Assignments" },
] as const;

export function tabActive(pathname: string, href: string, match?: readonly string[]): boolean {
  const paths = match ?? [href];
  return paths.some((p) => pathname === p || pathname.startsWith(`${p}/`));
}