export type HelpDomain =
  | "shell"
  | "auth"
  | "live"
  | "write-command"
  | "audit"
  | "approvals"
  | "registry"
  | "onboarding"
  | "access"
  | "logbook-console"
  | "logbook-field"
  | "recipes"
  | "hmi"
  | "shift-reports";

export type HelpScreenId =
  | "login"
  | "console-shell"
  | "live"
  | "audit"
  | "approvals"
  | "registry"
  | "onboarding"
  | "access"
  | "logbook-monitor"
  | "logbook-catalog"
  | "logbook-qr"
  | "logbook-field-access"
  | "logbook-export"
  | "logbook-approvals"
  | "logbook-assignments"
  | "logbook-audit"
  | "logbook-timeline"
  | "logbook-reports"
  | "logbook-report-formats"
  | "round-sign-in"
  | "round-scanner"
  | "round-scan"
  | "recipes"
  | "hmi-runtime"
  | "hmi-studio"
  | "shift-reports"
  | "shift-report-runs";

export type HelpAudience = "all" | "operator" | "supervisor" | "admin";

export type HelpEntryBase = {
  readonly domain: HelpDomain;
  readonly screens: readonly HelpScreenId[];
  readonly title: string;
  readonly meaning: string;
  readonly functionality: string;
  readonly safetyNote?: string;
  readonly example?: string;
  readonly audience?: HelpAudience;
};

export type HelpEntryDefinition = HelpEntryBase & {
  readonly id: string;
};


export type HelpCopyVars = {
  readonly siteLabel?: string;
  readonly lineLabel?: string;
};

export type InfoDisclosureVariant = "console" | "field";