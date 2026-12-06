import { Suspense } from "react";
import { BrandLogo } from "@/components/BrandLogo";
import { LoginForm } from "@/components/LoginForm";
import { LoginSparklesShell } from "@/components/LoginSparklesShell";
import { GlowingStarsBackgroundCard } from "@/components/ui/glowing-stars";
import { SCADA_GLOWING_STAR_PROPS } from "@/lib/scadaGlowingStars";

export default function LoginPage() {
  return (
    <LoginSparklesShell>
      <GlowingStarsBackgroundCard
        layout="overlay-header"
        className="rounded-md border border-border bg-card p-6"
        illustrationClassName="h-32 w-full"
        {...SCADA_GLOWING_STAR_PROPS}
      >
        <div className="relative mb-5 flex items-center gap-3 pb-1">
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
        <div className="rounded-md border border-border bg-background p-4">
          <Suspense fallback={<p className="text-sm text-muted-foreground">Loading…</p>}>
            <LoginForm />
          </Suspense>
        </div>
      </GlowingStarsBackgroundCard>
    </LoginSparklesShell>
  );
}