"use client";

import type { CSSProperties, ReactNode } from "react";
import { hmiBackgroundUrl } from "@/lib/hmiApi";
import { hmiCanvasGridPaths } from "@/lib/hmi/canvasGrid";
import { percentPos, percentSize } from "@/lib/hmiScale";
import type { HmiElement } from "@/lib/hmiTypes";
import { cn } from "@/lib/utils";

function shapeRotationStyle(el: HmiElement): CSSProperties {
  const deg =
    el.type === "SYMBOL" || el.type === "PIPE" ? (el.rotationDeg ?? 0) : 0;
  if (!deg) return {};
  return { transform: `rotate(${deg}deg)`, transformOrigin: "center center" };
}

export function HmiCanvasStage({
  canvasWidth,
  canvasHeight,
  hasBackground,
  screenId,
  versionId,
  backgroundRevision,
  elements,
  renderElement,
  className,
  showGrid = false,
  gridSpacing = 8,
  onCanvasClick,
  onCanvasPointerDown,
}: {
  canvasWidth: number;
  canvasHeight: number;
  hasBackground: boolean;
  screenId?: string;
  versionId?: string;
  backgroundRevision?: number;
  elements: HmiElement[];
  renderElement: (el: HmiElement) => ReactNode;
  className?: string;
  showGrid?: boolean;
  gridSpacing?: number;
  onCanvasClick?: () => void;
  onCanvasPointerDown?: (e: React.PointerEvent) => void;
}) {
  const sorted = [...elements].sort((a, b) => a.z - b.z || a.id.localeCompare(b.id));
  const grid = hmiCanvasGridPaths(gridSpacing, canvasWidth, canvasHeight);
  const bgSrc =
    hasBackground && screenId && versionId && backgroundRevision != null
      ? hmiBackgroundUrl(screenId, versionId, backgroundRevision)
      : null;

  return (
    <div
      className={cn(
        "relative w-full overflow-hidden border border-border bg-card shadow-[inset_0_1px_0_0_rgba(255,255,255,0.06)]",
        className,
      )}
      style={{ aspectRatio: `${canvasWidth} / ${canvasHeight}` }}
      data-hmi-canvas-stage
      onClick={onCanvasClick}
      onPointerDown={(e) => {
        if (e.button !== 0) return;
        const target = e.target as HTMLElement;
        if (target.closest("[data-hmi-widget-shell]")) return;
        onCanvasPointerDown?.(e);
      }}
      role="presentation"
    >
      {bgSrc ? (
        <img
          src={bgSrc}
          alt=""
          className="pointer-events-none absolute inset-0 size-full object-fill"
          draggable={false}
        />
      ) : null}
      {showGrid ? (
        <svg
          data-testid="hmi-canvas-grid"
          aria-hidden
          className="pointer-events-none absolute inset-0 size-full"
          viewBox={`0 0 ${canvasWidth} ${canvasHeight}`}
          preserveAspectRatio="none"
          style={{ position: "absolute", inset: 0, width: "100%", height: "100%" }}
        >
          <path
            d={grid.d}
            fill="none"
            stroke={grid.stroke}
            strokeWidth={1}
            vectorEffect="non-scaling-stroke"
          />
        </svg>
      ) : null}
      {sorted.map((el) => {
        const pos = percentPos(el.x, el.y, canvasWidth, canvasHeight);
        const size = percentSize(el.width, el.height, canvasWidth, canvasHeight);
        return (
          <div
            key={el.id}
            data-hmi-widget-shell
            className="absolute overflow-visible"
            style={{ ...pos, ...size, zIndex: el.z, ...shapeRotationStyle(el) }}
          >
            {renderElement(el)}
          </div>
        );
      })}
    </div>
  );
}