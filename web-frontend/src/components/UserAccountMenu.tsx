"use client";

import {
  useCallback,
  useEffect,
  useId,
  useLayoutEffect,
  useRef,
  useState,
  type CSSProperties,
} from "react";
import { createPortal } from "react-dom";
import { ChevronDown, LogOut } from "lucide-react";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { cn } from "@/lib/utils";

const MENU_WIDTH_PX = 208;

function initials(displayName: string): string {
  return displayName
    .split(/\s+/)
    .filter(Boolean)
    .map((part) => part[0] ?? "")
    .join("")
    .slice(0, 2)
    .toUpperCase();
}

type Props = {
  displayName: string;
  role: string;
  onSignOut: () => void;
};

export function UserAccountMenu({ displayName, role, onSignOut }: Props) {
  const [open, setOpen] = useState(false);
  const [menuStyle, setMenuStyle] = useState<CSSProperties | null>(null);
  const [mounted, setMounted] = useState(false);
  const triggerRef = useRef<HTMLButtonElement>(null);
  const menuRef = useRef<HTMLDivElement>(null);
  const menuId = useId();
  const monogram = initials(displayName);

  useEffect(() => {
    setMounted(true);
  }, []);

  const updateMenuPosition = useCallback(() => {
    const trigger = triggerRef.current;
    if (!trigger) {
      return;
    }
    const rect = trigger.getBoundingClientRect();
    setMenuStyle({
      position: "fixed",
      top: rect.bottom + 4,
      left: Math.max(8, rect.right - MENU_WIDTH_PX),
      width: MENU_WIDTH_PX,
      zIndex: 50,
    });
  }, []);

  useLayoutEffect(() => {
    if (!open) {
      setMenuStyle(null);
      return;
    }
    updateMenuPosition();
    window.addEventListener("resize", updateMenuPosition);
    window.addEventListener("scroll", updateMenuPosition, true);
    return () => {
      window.removeEventListener("resize", updateMenuPosition);
      window.removeEventListener("scroll", updateMenuPosition, true);
    };
  }, [open, updateMenuPosition]);

  useEffect(() => {
    if (!open) {
      return;
    }
    const onPointerDown = (event: MouseEvent) => {
      const target = event.target as Node;
      if (triggerRef.current?.contains(target) || menuRef.current?.contains(target)) {
        return;
      }
      setOpen(false);
    };
    const onKeyDown = (event: KeyboardEvent) => {
      if (event.key === "Escape") {
        setOpen(false);
      }
    };
    document.addEventListener("mousedown", onPointerDown);
    document.addEventListener("keydown", onKeyDown);
    return () => {
      document.removeEventListener("mousedown", onPointerDown);
      document.removeEventListener("keydown", onKeyDown);
    };
  }, [open]);

  const menuPanel =
    open && menuStyle ? (
      <div
        ref={menuRef}
        id={menuId}
        role="menu"
        style={menuStyle}
        className="rounded-lg border border-slate-800 bg-slate-950 p-3 shadow-lg"
      >
        <p className="truncate text-sm font-medium text-slate-100">{displayName}</p>
        <Badge variant="slate" className="mt-2 font-mono text-[10px] uppercase">
          {role}
        </Badge>
        <Button
          size="sm"
          variant="secondary"
          role="menuitem"
          className="mt-3 w-full gap-2"
          onClick={() => {
            setOpen(false);
            void onSignOut();
          }}
        >
          <LogOut className="h-3.5 w-3.5 shrink-0" aria-hidden />
          Log out
        </Button>
      </div>
    ) : null;

  return (
    <div className="relative shrink-0">
      <button
        ref={triggerRef}
        type="button"
        aria-haspopup="menu"
        aria-expanded={open}
        aria-controls={menuId}
        className={cn(
          "flex h-8 items-center gap-1.5 rounded-lg border border-slate-800 bg-slate-900/80 px-2 text-xs font-medium text-slate-200",
          "hover:bg-slate-800/80 focus-visible:outline-none focus-visible:ring-1 focus-visible:ring-cyan-500/50",
        )}
        onClick={() => setOpen((value) => !value)}
      >
        <span
          aria-hidden
          className="flex h-6 w-6 items-center justify-center rounded-md bg-slate-800 font-mono text-[10px] text-cyan-400"
        >
          {monogram}
        </span>
        <span className="hidden max-w-[7rem] truncate sm:inline">{displayName}</span>
        <ChevronDown
          className={cn(
            "h-3.5 w-3.5 shrink-0 text-slate-400 transition-transform",
            open && "rotate-180",
          )}
        />
      </button>
      {mounted && menuPanel ? createPortal(menuPanel, document.body) : null}
    </div>
  );
}