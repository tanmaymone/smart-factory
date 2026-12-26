"use client";

import {
  DEFAULT_SHAPE_STROKE_WIDTH,
  DEFAULT_TRIANGLE_VERTS,
  triangleVertsOrDefault,
  type HmiTriangleVerts,
} from "@/lib/hmi/shapeStyle";
import type { HmiPipeArrows, HmiSymbolKey } from "@/lib/hmiTypes";
import { cn } from "@/lib/utils";

export function resolveRenderableSymbolKey(symbolKey: string): HmiSymbolKey {
  if (symbolKey === "TRIANGLE" || symbolKey === "RECTANGLE" || symbolKey === "CIRCLE") {
    return symbolKey;
  }
  return "RECTANGLE";
}

export function HmiSymbolGraphic({
  symbolKey,
  className,
  fill,
  stroke,
  strokeWidth = DEFAULT_SHAPE_STROKE_WIDTH,
  triangleVerts,
}: {
  symbolKey: string;
  className?: string;
  fill?: string;
  stroke?: string;
  strokeWidth?: number;
  triangleVerts?: HmiTriangleVerts | null;
}) {
  const key = resolveRenderableSymbolKey(symbolKey);
  const strokeColor = stroke ?? "currentColor";
  const fillColor = fill ?? "none";
  const sw = strokeWidth;

  const graphic = (() => {
    switch (key) {
      case "TRIANGLE": {
        const verts = triangleVertsOrDefault(triangleVerts ?? undefined);
        const points = verts.map((v) => `${v.x * 24},${v.y * 24}`).join(" ");
        return (
          <svg viewBox="0 0 24 24" className={cn("size-full", className)} aria-hidden>
            <polygon points={points} stroke={strokeColor} strokeWidth={sw} fill={fillColor} />
          </svg>
        );
      }
      case "RECTANGLE":
        return (
          <svg viewBox="0 0 24 24" className={cn("size-full", className)} aria-hidden>
            <rect
              x="4"
              y="6"
              width="16"
              height="12"
              stroke={strokeColor}
              strokeWidth={sw}
              fill={fillColor}
            />
          </svg>
        );
      case "CIRCLE":
        return (
          <svg viewBox="0 0 24 24" className={cn("size-full", className)} aria-hidden>
            <ellipse
              cx="12"
              cy="12"
              rx="8"
              ry="8"
              stroke={strokeColor}
              strokeWidth={sw}
              fill={fillColor}
            />
          </svg>
        );
    }
  })();

  return graphic;
}

export function triangleVertexPercent(verts: HmiTriangleVerts | null | undefined, index: number) {
  const v = triangleVertsOrDefault(verts ?? DEFAULT_TRIANGLE_VERTS)[index]!;
  return { left: `${v.x * 100}%`, top: `${v.y * 100}%` };
}

type PipeAxisEnd = "e" | "w" | "n" | "s";

function pipeArrowPolygon(
  tipX: number,
  tipY: number,
  dir: PipeAxisEnd,
  head: number,
): string {
  const half = head / 2;
  switch (dir) {
    case "e":
      return `${tipX},${tipY} ${tipX - head},${tipY - half} ${tipX - head},${tipY + half}`;
    case "w":
      return `${tipX},${tipY} ${tipX + head},${tipY - half} ${tipX + head},${tipY + half}`;
    case "s":
      return `${tipX},${tipY} ${tipX - half},${tipY - head} ${tipX + half},${tipY - head}`;
    case "n":
      return `${tipX},${tipY} ${tipX - half},${tipY + head} ${tipX + half},${tipY + head}`;
  }
}

/** Line + arrowheads in element pixel space so pipe length tracks width/height. */
export function hmiPipeLayout(
  boxWidth: number,
  boxHeight: number,
  arrows: HmiPipeArrows,
  strokeWidth: number,
) {
  const w = Math.max(1, boxWidth);
  const h = Math.max(1, boxHeight);
  const head = Math.min(Math.max(strokeWidth * 2.5, 3), h * 0.9);
  const inset = Math.max(1, strokeWidth * 0.5);
  const y = h / 2;
  const hasEnd = arrows === "ONE" || arrows === "BOTH";
  const hasStart = arrows === "BOTH";
  return {
    viewW: w,
    viewH: h,
    line: {
      x1: hasStart ? head : inset,
      y1: y,
      x2: hasEnd ? w - head : w - inset,
      y2: y,
    },
    heads: [
      ...(hasEnd ? [{ points: pipeArrowPolygon(w - inset, y, "e", head) }] : []),
      ...(hasStart ? [{ points: pipeArrowPolygon(inset, y, "w", head) }] : []),
    ],
  };
}

export function HmiPipeGraphic({
  boxWidth,
  boxHeight,
  arrows,
  flowActive,
  className,
  stroke,
  strokeWidth = DEFAULT_SHAPE_STROKE_WIDTH,
}: {
  boxWidth: number;
  boxHeight: number;
  arrows: HmiPipeArrows;
  flowActive: boolean;
  className?: string;
  stroke?: string;
  strokeWidth?: number;
}) {
  const strokeColor = stroke ?? (flowActive ? "rgb(34 211 238)" : "currentColor");
  const layout = hmiPipeLayout(boxWidth, boxHeight, arrows, strokeWidth);

  const graphic = (
    <svg
      viewBox={`0 0 ${layout.viewW} ${layout.viewH}`}
      className={cn("size-full", className)}
      aria-hidden
    >
      <line
        x1={layout.line.x1}
        y1={layout.line.y1}
        x2={layout.line.x2}
        y2={layout.line.y2}
        stroke={strokeColor}
        strokeWidth={strokeWidth}
        strokeLinecap="round"
      />
      {layout.heads.map((head, i) => (
        <polygon key={i} points={head.points} fill={strokeColor} />
      ))}
    </svg>
  );

  return graphic;
}