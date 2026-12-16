"use client";

import { useCallback, useEffect, useState } from "react";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import {
  LAYOUT_BUTTON_TITLES,
  layoutAlignHint,
  layoutDistributeHint,
  layoutMatchHint,
  layoutZHint,
  type HmiAlignMode,
  type HmiZMode,
} from "@/lib/hmi/layoutToolbarHints";

export function HmiEditorToolbar({
  disabled,
  selectedCount,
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
  onGroup,
  onUngroup,
  canGroup,
  canUngroup,
}: {
  disabled: boolean;
  selectedCount: number;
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
  onAlign: (mode: HmiAlignMode) => void;
  onDistribute: (axis: "horizontal" | "vertical") => void;
  onMatch: (mode: "width" | "height" | "both") => void;
  onZ: (mode: HmiZMode) => void;
  onGroup: () => void;
  onUngroup: () => void;
  canGroup: boolean;
  canUngroup: boolean;
}) {
  const [layoutHint, setLayoutHint] = useState<string | null>(null);

  useEffect(() => {
    if (!layoutHint) return;
    const t = window.setTimeout(() => setLayoutHint(null), 10_000);
    return () => window.clearTimeout(t);
  }, [layoutHint]);

  const showHint = useCallback((message: string | null) => {
    if (message) setLayoutHint(message);
  }, []);

  const tryAlign = (mode: HmiAlignMode) => {
    const hint = layoutAlignHint(mode, selectedCount);
    if (hint) {
      showHint(hint);
      return;
    }
    setLayoutHint(null);
    onAlign(mode);
  };

  const tryDistribute = (axis: "horizontal" | "vertical") => {
    const hint = layoutDistributeHint(axis, selectedCount);
    if (hint) {
      showHint(hint);
      return;
    }
    setLayoutHint(null);
    onDistribute(axis);
  };

  const tryMatch = () => {
    const hint = layoutMatchHint(selectedCount);
    if (hint) {
      showHint(hint);
      return;
    }
    setLayoutHint(null);
    onMatch("both");
  };

  const tryZ = (mode: HmiZMode) => {
    const hint = layoutZHint(mode, selectedCount);
    if (hint) {
      showHint(hint);
      return;
    }
    setLayoutHint(null);
    onZ(mode);
  };

  return (
    <div className="space-y-2">
      {layoutHint ? (
        <p
          className="rounded-sm border border-amber-500/40 bg-amber-500/10 px-2 py-1.5 text-sm text-amber-400"
          role="status"
          data-testid="hmi-layout-toolbar-hint"
        >
          {layoutHint}
        </p>
      ) : null}
    <div className="flex flex-wrap items-end gap-2 border border-border bg-card p-2 text-compact">
      <div className="flex flex-wrap gap-1">
        <Button type="button" size="sm" variant="secondary" disabled={disabled || !canUndo} onClick={onUndo}>
          Undo
        </Button>
        <Button type="button" size="sm" variant="secondary" disabled={disabled || !canRedo} onClick={onRedo}>
          Redo
        </Button>
        <Button
          type="button"
          size="sm"
          variant="secondary"
          disabled={disabled || !canGroup}
          title="Group selected widgets (move together)"
          onClick={onGroup}
        >
          Group
        </Button>
        <Button
          type="button"
          size="sm"
          variant="secondary"
          disabled={disabled || !canUngroup}
          title="Ungroup selected widgets"
          onClick={onUngroup}
        >
          Ungroup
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
          <Button
            key={m}
            type="button"
            size="sm"
            variant="ghost"
            disabled={disabled}
            title={LAYOUT_BUTTON_TITLES.align[m]}
            onClick={() => tryAlign(m)}
          >
            {m}
          </Button>
        ))}
      </div>
      <Button
        type="button"
        size="sm"
        variant="ghost"
        disabled={disabled}
        title={LAYOUT_BUTTON_TITLES.distH}
        onClick={() => tryDistribute("horizontal")}
      >
        Dist H
      </Button>
      <Button
        type="button"
        size="sm"
        variant="ghost"
        disabled={disabled}
        title={LAYOUT_BUTTON_TITLES.distV}
        onClick={() => tryDistribute("vertical")}
      >
        Dist V
      </Button>
      <Button
        type="button"
        size="sm"
        variant="ghost"
        disabled={disabled}
        title={LAYOUT_BUTTON_TITLES.match}
        onClick={tryMatch}
      >
        Match
      </Button>
      <Button
        type="button"
        size="sm"
        variant="ghost"
        disabled={disabled}
        title={LAYOUT_BUTTON_TITLES.front}
        onClick={() => tryZ("front")}
      >
        Front
      </Button>
      <Button
        type="button"
        size="sm"
        variant="ghost"
        disabled={disabled}
        title={LAYOUT_BUTTON_TITLES.back}
        onClick={() => tryZ("bwd")}
      >
        Back
      </Button>
    </div>
    </div>
  );
}