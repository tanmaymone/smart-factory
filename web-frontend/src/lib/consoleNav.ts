import type { LucideIcon } from "lucide-react";
import {
  Activity,
  ClipboardList,
  FileText,
  KeyRound,
  Mail,
  Monitor,
  PencilRuler,
  Settings2,
  ShieldCheck,
  SlidersHorizontal,
  Tags,
  Waypoints,
} from "lucide-react";
import { isLogbookOperationsPath, isLogbookSetupPath } from "@/lib/logbookConsoleRoutes";

export type ConsoleNavItem = {
  href?: string;
  label: string;
  icon: LucideIcon;
  disabled?: boolean;
  disabledReason?: string;
  adminOnly?: boolean;
  logbookAdminOnly?: boolean;
  hmiWriteOnly?: boolean;
};

export type ConsoleNavGroup = {
  id: "operations" | "configuration";
  label: string;
  items: ConsoleNavItem[];
};

export const CONSOLE_NAV_GROUPS: ConsoleNavGroup[] = [
  {
    id: "operations",
    label: "Operations",
    items: [
      { href: "/", label: "Live Console", icon: Activity },
      { href: "/audit", label: "Audit Logbook", icon: FileText },
      { href: "/approvals", label: "Write Approvals", icon: ShieldCheck },
      { href: "/logbook/monitor", label: "Round logbook", icon: ClipboardList },
      { href: "/shift-reports", label: "Shift reports", icon: Mail },
      { href: "/hmi", label: "HMI", icon: Monitor },
    ],
  },
  {
    id: "configuration",
    label: "Configuration",
    items: [
      { href: "/registry", label: "Tag Registry", icon: Tags },
      { href: "/access", label: "Access", icon: KeyRound, adminOnly: true },
      { href: "/onboarding", label: "Onboarding", icon: Waypoints },
      { href: "/recipes", label: "Recipes", icon: SlidersHorizontal },
      {
        href: "/logbook/catalog",
        label: "Logbook Setup",
        icon: Settings2,
        logbookAdminOnly: true,
      },
      {
        href: "/hmi/studio",
        label: "HMI Studio",
        icon: PencilRuler,
        hmiWriteOnly: true,
      },
    ],
  },
];

export function isConsoleNavActive(pathname: string, href: string): boolean {
  if (href === "/") return pathname === "/";
  if (href === "/logbook/monitor") return isLogbookOperationsPath(pathname);
  if (href === "/logbook/catalog") return isLogbookSetupPath(pathname);
  if (href === "/hmi") return pathname === "/hmi" || pathname.startsWith("/hmi/");
  return pathname.startsWith(href);
}