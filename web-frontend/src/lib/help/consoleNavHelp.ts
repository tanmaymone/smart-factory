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
};

export const LOGBOOK_NAV_HELP_BY_LABEL: Record<string, HelpTermId> = {
  Monitor: "logbook.nav.monitor",
  "Area reports": "logbook.monitor.title",
  "Report formats": "logbook.admin-only",
  "Shift timeline": "logbook.monitor.title",
  "Export CSV": "logbook.admin-only",
  Catalog: "logbook.admin-only",
  "QR assets": "logbook.admin-only",
  "Field access": "logbook.admin-only",
  Approvals: "logbook.admin-only",
  Assignments: "logbook.admin-only",
  Audit: "logbook.admin-only",
};