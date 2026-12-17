"use client";

import { createContext, useContext, type ReactNode } from "react";
import {
  useShiftReportConsoleState,
  type ShiftReportConsoleState,
} from "@/hooks/useShiftReportConsoleState";

const ShiftReportContext = createContext<ShiftReportConsoleState | null>(null);

export function ShiftReportProvider({ children }: { children: ReactNode }) {
  const value = useShiftReportConsoleState();
  return <ShiftReportContext.Provider value={value}>{children}</ShiftReportContext.Provider>;
}

export function useShiftReportConsole(): ShiftReportConsoleState {
  const ctx = useContext(ShiftReportContext);
  if (!ctx) {
    throw new Error("useShiftReportConsole must be used within ShiftReportProvider");
  }
  return ctx;
}