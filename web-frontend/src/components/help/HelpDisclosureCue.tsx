"use client";

import { createContext, useContext, type ReactNode } from "react";

/** Resting prominence for `(i)` triggers when Definitions mode is on. */
export type HelpDisclosureCue = "standard" | "muted";

const HelpDisclosureCueContext = createContext<HelpDisclosureCue>("standard");

export function HelpDisclosureCueProvider({
  cue,
  children,
}: {
  cue: HelpDisclosureCue;
  children: ReactNode;
}) {
  return (
    <HelpDisclosureCueContext.Provider value={cue}>{children}</HelpDisclosureCueContext.Provider>
  );
}

export function useHelpDisclosureCue(): HelpDisclosureCue {
  return useContext(HelpDisclosureCueContext);
}