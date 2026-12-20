import type { HelpTermId } from "@/lib/help/glossary";

export const CONSOLE_NAV_HELP_BY_LABEL: Record<string, HelpTermId> = {
  "Live Console": "shell.nav.live",
  "Audit Logbook": "shell.nav.audit",
  "Write Approvals": "shell.nav.approvals",
  "Round logbook": "shell.nav.round-logbook",
  "Shift reports": "shell.nav.shift-reports",
  HMI: "shell.nav.hmi",
  "Tag Registry": "shell.nav.registry",
  Access: "shell.nav.access",
  Onboarding: "shell.nav.onboarding",
  Recipes: "shell.nav.recipes",
  "HMI Studio": "shell.nav.hmi-studio",
  "Logbook Setup": "logbook.admin-only",
};

export const LOGBOOK_NAV_HELP_BY_LABEL: Record<string, HelpTermId> = {
  Monitor: "logbook.nav.monitor",
  "Shift timeline": "logbook.monitor.title",
  Approvals: "logbook.admin-only",
  "Reports & Export": "logbook.area-reports.title",
  "Area reports": "logbook.area-reports.title",
  "Export CSV": "logbook.admin-only",
  "Catalog & QR": "logbook.admin-only",
  Catalog: "logbook.admin-only",
  "QR assets": "logbook.admin-only",
  "Field Team": "logbook.admin-only",
  "Field access": "logbook.admin-only",
  Assignments: "logbook.admin-only",
  "Report formats": "logbook.admin-only",
};