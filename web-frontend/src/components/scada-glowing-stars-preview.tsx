"use client";

import { BrandLogo } from "@/components/BrandLogo";
import {
  GlowingStarsBackgroundCard,
  GlowingStarsDescription,
  GlowingStarsTitle,
} from "@/components/ui/glowing-stars";
import { SCADA_GLOWING_STAR_PROPS } from "@/lib/scadaGlowingStars";

/** Sign-in card layout preview for `/demo/glowing-stars`. */
export function ScadaGlowingStarsSignInPreview() {
  return (
    <GlowingStarsBackgroundCard
      layout="overlay-header"
      className="w-full max-w-md rounded-md border border-border bg-card p-6"
      illustrationClassName="h-32 w-full"
      {...SCADA_GLOWING_STAR_PROPS}
    >
      <div className="relative mb-5 flex items-center gap-3 pb-1">
        <BrandLogo />
        <div>
          <p className="font-display text-xs uppercase tracking-[0.2em] text-muted-foreground">
            Smart Factory
          </p>
          <h2 className="font-display text-2xl font-semibold uppercase tracking-wide text-foreground">
            Sign in
          </h2>
        </div>
      </div>
      <div className="space-y-3 rounded-md border border-border bg-background p-4">
        <p className="text-sm text-muted-foreground">
          Stars stay in the header band; fields sit on a solid panel for readability.
        </p>
        <div className="h-9 rounded-md border border-border bg-card" aria-hidden />
        <div className="h-9 rounded-md border border-border bg-card" aria-hidden />
      </div>
    </GlowingStarsBackgroundCard>
  );
}

/** Stock Aceternity card with SCADA border radius only (default gradient + blue glow). */
export function ScadaGlowingStarsStockPreview() {
  return (
    <div className="flex justify-center py-6">
      <GlowingStarsBackgroundCard className="rounded-md border-border">
        <GlowingStarsTitle className="font-display uppercase tracking-wide">
          Aceternity default
        </GlowingStarsTitle>
        <GlowingStarsDescription className="text-sm text-[#eaeaea]">
          Reference palette from the registry demo. Compare to the overlay sign-in mock.
        </GlowingStarsDescription>
      </GlowingStarsBackgroundCard>
    </div>
  );
}