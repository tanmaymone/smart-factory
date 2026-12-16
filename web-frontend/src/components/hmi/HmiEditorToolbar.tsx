"use client";

import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";

export function HmiEditorToolbar({
  disabled,
  gridEnabled,
  gridSpacing,
  onGridEnabled,
  onGridSpacing,
  canvasWidth,
  canvasHeight,
  onCanvasSize,
  onUndo,
  onRedo,
  canUndo,
  canRedo,
  onZoomIn,
  onZoomOut,
  onZoomFit,
  onAlign,
  onDistribute,
  onMatch,
  onZ,
}: {
  disabled: boolean;
  gridEnabled: boolean;
  gridSpacing: number;
  onGridEnabled: (v: boolean) => void;
  onGridSpacing: (v: number) => void;
  canvasWidth: number;
  canvasHeight: number;
  onCanvasSize: (w: number, h: number) => void;
  onUndo: () => void;
  onRedo: () => void;
  canUndo: boolean;
  canRedo: boolean;
  onZoomIn: () => void;
  onZoomOut: () => void;
  onZoomFit: () => void;
  onAlign: (mode: "left" | "center" | "right" | "top" | "middle" | "bottom") => void;
  onDistribute: (axis: "horizontal" | "vertical") => void;
  onMatch: (mode: "width" | "height" | "both") => void;
  onZ: (mode: "front" | "back" | "fwd" | "bwd") => void;
}) {
  return (
    <div className="flex flex-wrap items-end gap-2 border border-border bg-card p-2 text-compact">
      <div className="flex flex-wrap gap-1">
        <Button type="button" size="sm" variant="secondary" disabled={disabled || !canUndo} onClick={onUndo}>
          Undo
        </Button>
        <Button type="button" size="sm" variant="secondary" disabled={disabled || !canRedo} onClick={onRedo}>
          Redo
        </Button>
      </div>
      <div className="flex gap-1">
        <Button type="button" size="sm" variant="ghost" onClick={onZoomOut}>
          −
        </Button>
        <Button type="button" size="sm" variant="ghost" onClick={onZoomFit}>
          Fit
        </Button>
        <Button type="button" size="sm" variant="ghost" onClick={onZoomIn}>
          +
        </Button>
      </div>
      <label className="flex items-center gap-1 text-xs text-muted-foreground">
        <input
          type="checkbox"
          checked={gridEnabled}
          disabled={disabled}
          onChange={(e) => onGridEnabled(e.target.checked)}
        />
        Grid
      </label>
      <Input
        type="number"
        className="h-8 w-14"
        disabled={disabled}
        value={gridSpacing}
        onChange={(e) => onGridSpacing(Number(e.target.value) || 8)}
      />
      <div className="flex items-center gap-1">
        <Label className="text-xs">W</Label>
        <Input
          type="number"
          className="h-8 w-16 font-mono"
          disabled={disabled}
          value={canvasWidth}
          onChange={(e) => onCanvasSize(Number(e.target.value), canvasHeight)}
        />
        <Label className="text-xs">H</Label>
        <Input
          type="number"
          className="h-8 w-16 font-mono"
          disabled={disabled}
          value={canvasHeight}
          onChange={(e) => onCanvasSize(canvasWidth, Number(e.target.value))}
        />
      </div>
      <div className="flex flex-wrap gap-1">
        {(["left", "center", "right", "top", "middle", "bottom"] as const).map((m) => (
          <Button key={m} type="button" size="sm" variant="ghost" disabled={disabled} onClick={() => onAlign(m)}>
            {m}
          </Button>
        ))}
      </div>
      <Button type="button" size="sm" variant="ghost" disabled={disabled} onClick={() => onDistribute("horizontal")}>
        Dist H
      </Button>
      <Button type="button" size="sm" variant="ghost" disabled={disabled} onClick={() => onDistribute("vertical")}>
        Dist V
      </Button>
      <Button type="button" size="sm" variant="ghost" disabled={disabled} onClick={() => onMatch("both")}>
        Match
      </Button>
      <Button type="button" size="sm" variant="ghost" disabled={disabled} onClick={() => onZ("front")}>
        Front
      </Button>
      <Button type="button" size="sm" variant="ghost" disabled={disabled} onClick={() => onZ("bwd")}>
        Back
      </Button>
    </div>
  );
}