import { Suspense } from "react";
import { BrandLogo } from "@/components/BrandLogo";
import { LoginForm } from "@/components/LoginForm";
import { ScadaConsoleShell } from "@/components/ScadaConsoleShell";

export default function LoginPage() {
  return (
    <ScadaConsoleShell frame={false} className="flex items-center justify-center px-6 py-10">
      <div className="w-full max-w-md rounded-md border border-border bg-panel p-6">
        <div className="mb-6 flex items-center gap-3">
          <BrandLogo priority />
          <div>
            <p className="font-display text-xs uppercase tracking-[0.2em] text-muted-foreground">
              Smart Factory
            </p>
            <h1 className="font-display text-2xl font-semibold uppercase tracking-wide text-foreground">
              Sign in
            </h1>
          </div>
        </div>
        <Suspense fallback={<p className="text-sm text-muted-foreground">Loading…</p>}>
          <LoginForm />
        </Suspense>
      </div>
    </ScadaConsoleShell>
  );
}