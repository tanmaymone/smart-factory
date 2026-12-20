"use client";

import type { ReactNode } from "react";
import Link from "next/link";
import { useAuth } from "@/components/AuthProvider";
import { Button } from "@/components/ui/button";
import { HelpModeToggle } from "@/components/help/HelpModeToggle";

export function FieldLogbookLayout({ children }: { children: ReactNode }) {
  const { state, signOut } = useAuth();

  return (
    <div className="min-h-screen bg-zinc-950 text-zinc-100">
      <header className="flex h-14 items-center justify-between gap-2 border-b border-amber-900/40 bg-zinc-900 px-4">
        <Link href="/round" className="font-display text-sm font-semibold uppercase tracking-wider text-amber-400">
          Round logbook
        </Link>
        <div className="flex items-center gap-2">
          <HelpModeToggle className="min-h-11 border-zinc-700 text-zinc-200" />
          {state.status === "authenticated" ? (
            <>
              <span className="text-compact text-zinc-400">{state.user.displayName}</span>
              <Button
                type="button"
                variant="secondary"
                size="sm"
                className="min-h-11 border-zinc-700 text-zinc-200"
                onClick={() => void signOut("/round/sign-in")}
              >
                Sign out
              </Button>
            </>
          ) : null}
        </div>
      </header>
      <main className="mx-auto w-full max-w-lg px-4 py-6">{children}</main>
    </div>
  );
}