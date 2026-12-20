"use client";

import { useCallback, useEffect, useRef, useState } from "react";
import { Button } from "@/components/ui/button";
import { cn } from "@/lib/utils";

export type ConsoleToastVariant = "success" | "error" | "neutral";

export function ConsoleToast({
  message,
  variant = "neutral",
  onDismiss,
  testId = "console-toast",
}: {
  message: string;
  variant?: ConsoleToastVariant;
  onDismiss: () => void;
  testId?: string;
}) {
  return (
    <div
      role={variant === "error" ? "alert" : "status"}
      data-testid={testId}
      className={cn(
        "fixed bottom-6 right-6 z-[60] w-[min(100vw-2rem,24rem)] rounded-sm border bg-card px-4 py-3 pr-10 text-sm shadow-[inset_0_1px_0_0_rgba(255,255,255,0.06)]",
        variant === "error"
          ? "border-rose-500/40 text-rose-100"
          : "border-border text-foreground",
      )}
    >
      <p>{message}</p>
      <Button
        type="button"
        variant="ghost"
        size="sm"
        className="absolute right-1 top-1 h-7 w-7 p-0"
        aria-label="Dismiss"
        onClick={onDismiss}
      >
        ×
      </Button>
    </div>
  );
}

export function useConsoleToast(autoDismissMs = 6000) {
  const [toast, setToast] = useState<{ message: string; variant: ConsoleToastVariant } | null>(
    null,
  );
  const timerRef = useRef<ReturnType<typeof setTimeout> | null>(null);

  const dismiss = useCallback(() => {
    if (timerRef.current) {
      clearTimeout(timerRef.current);
      timerRef.current = null;
    }
    setToast(null);
  }, []);

  const show = useCallback(
    (message: string, variant: ConsoleToastVariant = "neutral") => {
      setToast({ message, variant });
      if (timerRef.current) clearTimeout(timerRef.current);
      timerRef.current = setTimeout(() => {
        timerRef.current = null;
        setToast(null);
      }, autoDismissMs);
    },
    [autoDismissMs],
  );

  useEffect(() => {
    return () => {
      if (timerRef.current) clearTimeout(timerRef.current);
    };
  }, []);

  return { toast, show, dismiss };
}