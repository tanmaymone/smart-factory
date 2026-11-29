import DottedGlowBackgroundDemo from "@/components/dotted-glow-background-demo";
import { DottedGlowPreviewControls } from "@/components/DottedGlowPreviewControls";
import { ScadaDottedGlowShell } from "@/components/ScadaDottedGlowShell";

export default function DottedGlowPreviewPage() {
  return (
    <ScadaDottedGlowShell className="px-4 py-10 sm:px-6">
      <div className="mx-auto flex w-full max-w-4xl flex-col gap-8">
        <header className="space-y-2">
          <h1 className="text-lg font-medium text-slate-100">
            Dotted glow background (Aceternity)
          </h1>
          <p className="text-sm text-slate-400">
            Compare light and dark chrome. Toggle <code className="font-mono">html.dark</code> so
            the canvas picks dark CSS variables.
          </p>
          <DottedGlowPreviewControls />
        </header>

        <section className="space-y-3 rounded-lg border border-slate-800 bg-slate-900/50 p-6">
          <h2 className="text-sm font-medium text-slate-300">Light panel</h2>
          <div className="flex justify-center rounded-md bg-white p-8">
            <DottedGlowBackgroundDemo />
          </div>
        </section>

        <section className="space-y-3 rounded-lg border border-slate-800 bg-slate-900/50 p-6">
          <h2 className="text-sm font-medium text-slate-300">
            Dark panel (nested <code className="font-mono">.dark</code> for Tailwind{" "}
            <code className="font-mono">dark:</code> utilities)
          </h2>
          <div className="dark flex justify-center rounded-md bg-neutral-950 p-8">
            <DottedGlowBackgroundDemo />
          </div>
        </section>
      </div>
    </ScadaDottedGlowShell>
  );
}