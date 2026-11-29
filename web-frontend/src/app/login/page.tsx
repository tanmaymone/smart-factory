import { Suspense } from "react";
import { BrandLogo } from "@/components/BrandLogo";
import { LoginForm } from "@/components/LoginForm";
import { ScadaConsoleShell } from "@/components/ScadaConsoleShell";

export default function LoginPage() {
  return (
    <ScadaConsoleShell frame={false} className="flex items-center justify-center px-6 py-10">
      <div className="w-full max-w-md rounded-lg border border-slate-800 bg-panel p-6 shadow-lg">
        <div className="mb-6 flex items-center gap-3">
          <BrandLogo priority />
          <div>
            <p className="text-xs uppercase tracking-[0.2em] text-slate-400">Smart Factory</p>
            <h1 className="text-lg font-semibold text-slate-100">Sign in</h1>
          </div>
        </div>
        <Suspense fallback={<p className="text-sm text-slate-400">Loading…</p>}>
          <LoginForm />
        </Suspense>
      </div>
    </ScadaConsoleShell>
  );
}