"use client";

import { triangleVertexPercent } from "@/components/hmi/hmiSymbols";
import { triangleVertsOrDefault, type HmiTriangleVerts } from "@/lib/hmi/shapeStyle";
import { cn } from "@/lib/utils";
import type { PointerEvent } from "react";

const HANDLES = ["nw", "n", "ne", "e", "se", "s", "sw", "w"] as const;
export type ResizeHandle = (typeof HANDLES)[number];

export function HmiSelectionHandles({
  onResizeStart,
}: {
  onResizeStart: (handle: ResizeHandle, e: React.PointerEvent) => void;
}) {
  return (
    <>
      {HANDLES.map((h) => (
        <div
          key={h}
          role="presentation"
          data-hmi-resize=""
          className={cn(
            "absolute z-10 size-2 border border-border-emphasis bg-primary",
            h === "nw" && "-left-1 -top-1 cursor-nwse-resize",
            h === "n" && "left-1/2 -top-1 -translate-x-1/2 cursor-ns-resize",
            h === "ne" && "-right-1 -top-1 cursor-nesw-resize",
            h === "e" && "-right-1 top-1/2 -translate-y-1/2 cursor-ew-resize",
            h === "se" && "-bottom-1 -right-1 cursor-nwse-resize",
            h === "s" && "-bottom-1 left-1/2 -translate-x-1/2 cursor-ns-resize",
            h === "sw" && "-bottom-1 -left-1 cursor-nesw-resize",
            h === "w" && "-left-1 top-1/2 -translate-y-1/2 cursor-ew-resize",
          )}
          onPointerDown={(e) => {
            e.stopPropagation();
            onResizeStart(h, e);
          }}
        />
      ))}
    </>
  );
}

export function HmiTriangleVertexHandles({
  triangleVerts,
  onVertexStart,
}: {
  triangleVerts: HmiTriangleVerts | null | undefined;
  onVertexStart: (index: number, e: PointerEvent) => void;
}) {
  const verts = triangleVertsOrDefault(triangleVerts ?? undefined);
  return (
    <>
      {verts.map((_, index) => {
        const pos = triangleVertexPercent(verts, index);
        return (
          <div
            key={index}
            role="presentation"
            data-hmi-vertex=""
            className="absolute z-10 size-2.5 -translate-x-1/2 -translate-y-1/2 cursor-grab border border-cyan-500 bg-card shadow-[inset_0_1px_0_0_rgba(255,255,255,0.06)] active:cursor-grabbing"
            style={{ left: pos.left, top: pos.top }}
            onPointerDown={(e) => {
              e.stopPropagation();
              onVertexStart(index, e);
            }}
          />
        );
      })}
    </>
  );
}