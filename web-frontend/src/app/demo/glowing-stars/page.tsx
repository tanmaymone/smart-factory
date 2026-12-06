import Link from "next/link";
import {
  ScadaGlowingStarsSignInPreview,
  ScadaGlowingStarsStockPreview,
} from "@/components/scada-glowing-stars-preview";

export default function GlowingStarsPreviewPage() {
  return (
    <div className="min-h-screen bg-background px-4 py-10 sm:px-6">
      <div className="mx-auto flex w-full max-w-4xl flex-col gap-8">
        <header className="space-y-2">
          <h1 className="text-lg font-medium text-foreground">
            Glowing stars card (Aceternity)
          </h1>
          <p className="text-sm text-muted-foreground">
            Stars animate in a masked header band; form fields use a solid panel. Production target
            is
            the cloud{" "}
            <Link href="/login" className="text-foreground underline-offset-4 hover:underline">
              sign-in
            </Link>{" "}
            panel — preview that layout below without submitting credentials.
          </p>
        </header>

        <section className="space-y-3 rounded-lg border border-border bg-card/50 p-6">
          <h2 className="text-sm font-medium text-secondary-foreground">
            SCADA sign-in overlay (muted stars)
          </h2>
          <div className="flex justify-center">
            <ScadaGlowingStarsSignInPreview />
          </div>
        </section>

        <section className="space-y-3 rounded-lg border border-border bg-card/50 p-6">
          <h2 className="text-sm font-medium text-secondary-foreground">
            Registry default card (stacked layout)
          </h2>
          <ScadaGlowingStarsStockPreview />
        </section>
      </div>
    </div>
  );
}