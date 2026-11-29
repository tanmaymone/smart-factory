import type { LucideIcon } from "lucide-react";
import {
  Activity,
  ClipboardList,
  FileText,
  Tags,
  Waypoints,
} from "lucide-react";

export type ConsoleNavItem = {
  href?: string;
  label: string;
  icon: LucideIcon;
  disabled?: boolean;
  disabledReason?: string;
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
      {
        label: "Round Logbook",
        icon: ClipboardList,
        disabled: true,
        disabledReason: "Shipping in Milestone 5",
      },
    ],
  },
  {
    id: "configuration",
    label: "Configuration",
    items: [
      { href: "/registry", label: "Tag Registry", icon: Tags },
      { href: "/onboarding", label: "Onboarding", icon: Waypoints },
    ],
  },
];

export function isConsoleNavActive(pathname: string, href: string): boolean {
  if (href === "/") return pathname === "/";
  return pathname.startsWith(href);
}