"use client";

import { useCallback, useSyncExternalStore } from "react";
import Link from "next/link";
import { usePathname, useSearchParams } from "next/navigation";
import { ChevronLeft, ChevronRight } from "lucide-react";
import { BrandLogo } from "@/components/BrandLogo";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import {
  CONSOLE_NAV_GROUPS,
  isConsoleNavActive,
  type ConsoleNavItem,
} from "@/lib/consoleNav";
import { useAuth } from "@/components/AuthProvider";
import { canAdminLogbook, canManageActors, canWriteHmi } from "@/lib/authPolicy";
import { NavItemWithInfo } from "@/components/help/NavItemWithInfo";
import { CONSOLE_NAV_HELP_BY_LABEL } from "@/lib/help/consoleNavHelp";
import { cn } from "@/lib/utils";

const STORAGE_KEY = "sf-console-sidebar-collapsed";
const SIDEBAR_CHANGE = "sf-console-sidebar-change";

function readCollapsed(): boolean {
  try {
    return localStorage.getItem(STORAGE_KEY) === "1";
  } catch {
    return false;
  }
}

function subscribeSidebarCollapsed(onChange: () => void) {
  const handler = () => onChange();
  window.addEventListener(SIDEBAR_CHANGE, handler);
  window.addEventListener("storage", handler);
  return () => {
    window.removeEventListener(SIDEBAR_CHANGE, handler);
    window.removeEventListener("storage", handler);
  };
}

function useSidebarCollapsed() {
  const collapsed = useSyncExternalStore(
    subscribeSidebarCollapsed,
    readCollapsed,
    () => false,
  );

  const toggle = useCallback(() => {
    const next = !readCollapsed();
    try {
      localStorage.setItem(STORAGE_KEY, next ? "1" : "0");
    } catch {
      /* ignore */
    }
    window.dispatchEvent(new Event(SIDEBAR_CHANGE));
  }, []);

  return { collapsed, toggle };
}

function NavItem({
  item,
  href,
  active,
  collapsed,
}: {
  item: ConsoleNavItem;
  href: string;
  active: boolean;
  collapsed: boolean;
}) {
  const Icon = item.icon;
  const className = cn(
    "flex w-full items-center gap-2.5 rounded-md py-2 text-sm font-medium transition-colors",
    active
      ? "border-l-2 border-primary bg-muted px-2.5 pl-[calc(0.625rem-2px)] text-foreground"
      : "px-2.5 text-muted-foreground hover:bg-accent hover:text-foreground",
    collapsed && "justify-center border-l-0 px-2",
  );

  const label = (
    <>
      <Icon className="size-4 shrink-0" aria-hidden />
      {!collapsed ? <span className="truncate">{item.label}</span> : null}
    </>
  );

  if (item.disabled) {
    return (
      <span
        title={item.disabledReason}
        className={cn(
          className,
          "cursor-not-allowed opacity-50 hover:bg-transparent hover:text-muted-foreground",
        )}
        aria-disabled
      >
        {label}
        {!collapsed ? (
          <Badge variant="slate" className="ml-auto shrink-0 text-compact uppercase">
            Soon
          </Badge>
        ) : null}
      </span>
    );
  }

  const link = (
    <Link href={href} className={className} title={collapsed ? item.label : undefined}>
      {label}
    </Link>
  );

  const helpId = CONSOLE_NAV_HELP_BY_LABEL[item.label];
  if (collapsed || !helpId) {
    return link;
  }

  return <NavItemWithInfo link={link} termId={helpId} />;
}

export function ConsoleSidebarFallback() {
  return (
    <aside
      className="sticky top-0 flex h-screen w-56 shrink-0 flex-col self-start border-r border-sidebar-border bg-sidebar"
      aria-hidden
    >
      <div className="h-14 border-b border-border" />
    </aside>
  );
}

export function ConsoleSidebar() {
  const pathname = usePathname();
  const searchParams = useSearchParams();
  const { state: authState } = useAuth();
  const manageActors =
    authState.status === "authenticated" && canManageActors(authState.user.role);
  const writeHmi =
    authState.status === "authenticated" && canWriteHmi(authState.user.role);
  const adminLogbook =
    authState.status === "authenticated" && canAdminLogbook(authState.user.role);
  const { collapsed, toggle } = useSidebarCollapsed();
  const siteId = searchParams.get("siteId")?.trim() ?? "";
  const lineId = searchParams.get("lineId")?.trim() ?? "";
  const qs =
    siteId && lineId
      ? `?siteId=${encodeURIComponent(siteId)}&lineId=${encodeURIComponent(lineId)}`
      : "";

  return (
    <aside
      className={cn(
        "sticky top-0 flex h-screen shrink-0 flex-col self-start border-r border-sidebar-border bg-sidebar transition-[width] duration-200",
        collapsed ? "w-[4.25rem]" : "w-56",
      )}
    >
      <div
        className={cn(
          "flex h-14 shrink-0 items-center border-b border-border",
          collapsed ? "justify-center px-2" : "gap-2.5 px-3",
        )}
      >
        <Link href={`/${qs}`} className="flex items-center gap-2.5" title="Smart Factory">
          <BrandLogo priority className="h-7 w-7 shrink-0" />
          {!collapsed ? (
            <span className="font-display text-xs font-semibold uppercase tracking-wider text-foreground">
              SMART FACTORY
            </span>
          ) : null}
        </Link>
      </div>

      <nav className="flex flex-1 flex-col gap-6 overflow-y-auto p-2">
        {CONSOLE_NAV_GROUPS.map((group) => (
          <div key={group.id} className="flex flex-col gap-1">
            {!collapsed ? (
              <p className="font-display px-2.5 pb-1 text-xs font-medium uppercase tracking-wider text-muted-foreground">
                {group.label}
              </p>
            ) : (
              <div className="mx-auto h-px w-6 bg-border" aria-hidden />
            )}
            {group.items.map((item) => {
              if (item.adminOnly && !manageActors) return null;
              if (item.logbookAdminOnly && !adminLogbook) return null;
              if (item.hmiWriteOnly && !writeHmi) return null;
              const active = item.href
                ? isConsoleNavActive(pathname, item.href)
                : false;
              const href = item.href ? `${item.href}${qs}` : "#";
              return (
                <NavItem
                  key={item.label}
                  item={item}
                  href={href}
                  active={active}
                  collapsed={collapsed}
                />
              );
            })}
          </div>
        ))}
      </nav>

      <div className="border-t border-border p-2">
        <Button
          type="button"
          variant="ghost"
          size="sm"
          className={cn(
            "w-full text-muted-foreground hover:text-foreground",
            collapsed ? "px-0" : "justify-start",
          )}
          onClick={toggle}
          aria-expanded={!collapsed}
          aria-label={collapsed ? "Expand sidebar" : "Collapse sidebar"}
        >
          {collapsed ? (
            <ChevronRight className="size-4" />
          ) : (
            <>
              <ChevronLeft className="size-4" />
              <span className="text-xs">Collapse</span>
            </>
          )}
        </Button>
      </div>
    </aside>
  );
}