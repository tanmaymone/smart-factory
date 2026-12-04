"use client";

import type { ReactNode } from "react";
import { useCallback } from "react";
import type { Engine } from "@tsparticles/engine";
import { ParticlesProvider } from "@tsparticles/react";
import { loadSlim } from "@tsparticles/slim";
import { SparklesCore } from "@/components/ui/sparkles";

type LoginSparklesShellProps = {
  children: ReactNode;
};

/** Full-viewport sparkles backdrop for the cloud sign-in page (Aceternity pattern). */
export function LoginSparklesShell({ children }: LoginSparklesShellProps) {
  const initParticles = useCallback(async (engine: Engine) => {
    await loadSlim(engine);
  }, []);

  return (
    <ParticlesProvider init={initParticles}>
      <div className="relative flex min-h-screen w-full flex-col items-center justify-center overflow-hidden bg-background px-6 py-10">
        <div className="pointer-events-none absolute inset-0">
          <SparklesCore
            id="login-sparkles"
            background="transparent"
            minSize={0.4}
            maxSize={1.1}
            particleDensity={72}
            particleColor="#96A0B0"
            className="h-full w-full"
          />
        </div>
        <div className="relative z-20 w-full max-w-md">{children}</div>
      </div>
    </ParticlesProvider>
  );
}