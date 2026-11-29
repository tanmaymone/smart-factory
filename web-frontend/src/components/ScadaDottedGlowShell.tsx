import type { ReactNode } from "react";
import { DottedGlowBackground } from "@/components/ui/dotted-glow-background";

type ScadaDottedGlowShellProps = {
  children: ReactNode;
  className?: string;
};

/**
 * Full-viewport SCADA shell with a subtle animated dot field (replaces static dot-grid).
 */
export function ScadaDottedGlowShell({
  children,
  className = "",
}: ScadaDottedGlowShellProps) {
  return (
    <>
      <DottedGlowBackground
        attach="fixed"
        className="pointer-events-none"
        opacity={0.55}
        gap={12}
        radius={1.5}
        colorLightVar="--color-slate-600"
        glowColorLightVar="--color-cyan-500"
        colorDarkVar="--color-slate-500"
        glowColorDarkVar="--color-cyan-600"
        darkColor="rgb(100, 116, 139)"
        darkGlowColor="rgba(6, 182, 212, 0.85)"
        backgroundOpacity={0}
        speedMin={0.25}
        speedMax={1.2}
        speedScale={0.85}
      />
      <div className={`relative z-10 min-h-screen ${className}`.trim()}>{children}</div>
    </>
  );
}