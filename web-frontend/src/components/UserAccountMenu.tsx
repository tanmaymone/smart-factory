"use client";

import { useEffect, useId, useRef, useState } from "react";
import { ChevronDown } from "lucide-react";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { cn } from "@/lib/utils";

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
  const rootRef = useRef<HTMLDivElement>(null);
  const menuId = useId();
  const monogram = initials(displayName);

  useEffect(() => {
    if (!open) {
      return;
    }
    const onPointerDown = (event: MouseEvent) => {
      if (!rootRef.current?.contains(event.target as Node)) {
        setOpen(false);
      }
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

  return (
    <div ref={rootRef} className="relative shrink-0">
      <button
        type="button"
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
        <ChevronDown className="h-3.5 w-3.5 shrink-0 text-slate-400" />
      </button>
      {open ? (
        <div
          id={menuId}
          role="menu"
          className="absolute right-0 z-50 mt-1 w-52 rounded-lg border border-slate-800 bg-slate-950 p-3 shadow-lg"
        >
          <p className="truncate text-sm font-medium text-slate-100">{displayName}</p>
          <Badge variant="slate" className="mt-2 font-mono text-[10px] uppercase">
            {role}
          </Badge>
          <Button
            size="sm"
            variant="secondary"
            className="mt-3 w-full"
            onClick={() => {
              setOpen(false);
              void onSignOut();
            }}
          >
            Sign out
          </Button>
        </div>
      ) : null}
    </div>
  );
}