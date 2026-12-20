"use client";

import {
  createContext,
  useCallback,
  useContext,
  useEffect,
  useMemo,
  useState,
  type ReactNode,
} from "react";

const STORAGE_KEY = "sf-help-definitions-visible";

function readStored(): boolean {
  try {
    return localStorage.getItem(STORAGE_KEY) === "1";
  } catch {
    return false;
  }
}

function writeStored(value: boolean): void {
  try {
    localStorage.setItem(STORAGE_KEY, value ? "1" : "0");
  } catch {
    /* ignore */
  }
}

function isEditableTarget(target: EventTarget | null): boolean {
  if (!(target instanceof HTMLElement)) {
    return false;
  }
  const tag = target.tagName;
  if (tag === "INPUT" || tag === "TEXTAREA" || tag === "SELECT") {
    return true;
  }
  return target.isContentEditable;
}

type HelpModeContextValue = {
  definitionsVisible: boolean;
  setDefinitionsVisible: (next: boolean) => void;
  toggleDefinitionsVisible: () => void;
};

const HelpModeContext = createContext<HelpModeContextValue | null>(null);

export type HelpModeProviderProps = {
  children: ReactNode;
  /** Test-only override; skips localStorage on first paint when set. */
  defaultDefinitionsVisible?: boolean;
};

export function HelpModeProvider({
  children,
  defaultDefinitionsVisible,
}: HelpModeProviderProps) {
  const [definitionsVisible, setDefinitionsVisibleState] = useState(() =>
    defaultDefinitionsVisible !== undefined ? defaultDefinitionsVisible : readStored(),
  );

  const setDefinitionsVisible = useCallback((next: boolean) => {
    setDefinitionsVisibleState(next);
    writeStored(next);
    document.documentElement.dataset.sfHelpDefinitions = next ? "on" : "off";
  }, []);

  const toggleDefinitionsVisible = useCallback(() => {
    setDefinitionsVisibleState((prev) => {
      const next = !prev;
      writeStored(next);
      document.documentElement.dataset.sfHelpDefinitions = next ? "on" : "off";
      return next;
    });
  }, []);

  useEffect(() => {
    document.documentElement.dataset.sfHelpDefinitions = definitionsVisible ? "on" : "off";
  }, [definitionsVisible]);

  useEffect(() => {
    const onStorage = (event: StorageEvent) => {
      if (event.key !== STORAGE_KEY) {
        return;
      }
      setDefinitionsVisibleState(event.newValue === "1");
    };
    window.addEventListener("storage", onStorage);
    return () => window.removeEventListener("storage", onStorage);
  }, []);

  useEffect(() => {
    const onKeyDown = (event: KeyboardEvent) => {
      if (event.key !== "?" || event.altKey || event.ctrlKey || event.metaKey) {
        return;
      }
      if (isEditableTarget(event.target)) {
        return;
      }
      event.preventDefault();
      toggleDefinitionsVisible();
    };
    window.addEventListener("keydown", onKeyDown);
    return () => window.removeEventListener("keydown", onKeyDown);
  }, [toggleDefinitionsVisible]);

  const value = useMemo(
    () => ({
      definitionsVisible,
      setDefinitionsVisible,
      toggleDefinitionsVisible,
    }),
    [definitionsVisible, setDefinitionsVisible, toggleDefinitionsVisible],
  );

  return <HelpModeContext.Provider value={value}>{children}</HelpModeContext.Provider>;
}

export function useHelpMode(): HelpModeContextValue {
  const ctx = useContext(HelpModeContext);
  if (!ctx) {
    throw new Error("useHelpMode must be used within HelpModeProvider");
  }
  return ctx;
}

export function useHelpModeOptional(): HelpModeContextValue | null {
  return useContext(HelpModeContext);
}