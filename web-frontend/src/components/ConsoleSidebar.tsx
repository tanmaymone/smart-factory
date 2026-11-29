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
    "flex w-full items-center gap-2.5 rounded-md px-2.5 py-2 text-sm font-medium transition-colors",
    active
      ? "bg-slate-800 text-cyan-400"
      : "text-slate-400 hover:bg-slate-900 hover:text-slate-200",
    collapsed && "justify-center px-2",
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
          "cursor-not-allowed opacity-50 hover:bg-transparent hover:text-slate-400",
        )}
        aria-disabled
      >
        {label}
        {!collapsed ? (
          <Badge variant="slate" className="ml-auto shrink-0 text-[10px] uppercase">
            Soon
          </Badge>
        ) : null}
      </span>
    );
  }

  return (
    <Link href={href} className={className} title={collapsed ? item.label : undefined}>
      {label}
    </Link>
  );
}

export function ConsoleSidebarFallback() {
  return (
    <aside
      className="flex w-56 shrink-0 flex-col border-r border-slate-800 bg-slate-950"
      aria-hidden
    >
      <div className="h-14 border-b border-slate-800" />
    </aside>
  );
}

export function ConsoleSidebar() {
  const pathname = usePathname();
  const searchParams = useSearchParams();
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
        "flex shrink-0 flex-col border-r border-slate-800 bg-slate-950 transition-[width] duration-200",
        collapsed ? "w-[4.25rem]" : "w-56",
      )}
    >
      <div
        className={cn(
          "flex h-14 shrink-0 items-center border-b border-slate-800",
          collapsed ? "justify-center px-2" : "gap-2.5 px-3",
        )}
      >
        <Link href={`/${qs}`} className="flex items-center gap-2.5" title="Smart Factory">
          <BrandLogo priority className="h-7 w-7 shrink-0" />
          {!collapsed ? (
            <span className="text-xs font-semibold tracking-wide text-slate-100">
              SMART FACTORY
            </span>
          ) : null}
        </Link>
      </div>

      <nav className="flex flex-1 flex-col gap-6 overflow-y-auto p-2">
        {CONSOLE_NAV_GROUPS.map((group) => (
          <div key={group.id} className="flex flex-col gap-1">
            {!collapsed ? (
              <p className="px-2.5 pb-1 text-[10px] font-medium uppercase tracking-wider text-slate-500">
                {group.label}
              </p>
            ) : (
              <div className="mx-auto h-px w-6 bg-slate-800" aria-hidden />
            )}
            {group.items.map((item) => {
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

      <div className="border-t border-slate-800 p-2">
        <Button
          type="button"
          variant="ghost"
          size="sm"
          className={cn(
            "w-full text-slate-400 hover:text-slate-200",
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