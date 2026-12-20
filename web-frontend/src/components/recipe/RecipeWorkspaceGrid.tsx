"use client";

import type { ReactNode } from "react";
import { cn } from "@/lib/utils";

export function RecipeWorkspaceGrid({
  left,
  center,
  right,
  className,
}: {
  left: ReactNode;
  center: ReactNode;
  right: ReactNode;
  className?: string;
}) {
  return (
    <div
      data-testid="recipe-workspace-grid"
      className={cn(
        "grid w-full max-w-[1600px] grid-cols-1 gap-4",
        "lg:grid-cols-[minmax(260px,280px)_minmax(0,1fr)]",
        "xl:grid-cols-[minmax(260px,280px)_minmax(0,1fr)_minmax(300px,340px)]",
        className,
      )}
    >
      <div data-testid="recipe-workspace-left" className="min-h-0 lg:sticky lg:top-4 lg:max-h-[calc(100vh-8rem)] lg:overflow-y-auto">
        {left}
      </div>
      <div data-testid="recipe-workspace-center" className="min-w-0 space-y-4">
        {center}
      </div>
      <div
        data-testid="recipe-workspace-right"
        className="min-w-0 space-y-4 lg:col-span-2 xl:col-span-1"
      >
        {right}
      </div>
    </div>
  );
}