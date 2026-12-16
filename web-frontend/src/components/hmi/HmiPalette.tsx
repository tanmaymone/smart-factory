"use client";

import { Button } from "@/components/ui/button";
import {
  createPaletteElement,
  HMI_PALETTE_TYPES,
  HMI_SHAPE_PALETTE_TYPES,
  shapePaletteLabel,
} from "@/lib/hmi/paletteDefaults";
import type { HmiElement } from "@/lib/hmiTypes";

function PaletteButton({
  label,
  paletteKey,
  disabled,
  canvasWidth,
  canvasHeight,
  onAdd,
}: {
  label: string;
  paletteKey: string;
  disabled: boolean;
  canvasWidth: number;
  canvasHeight: number;
  onAdd: (el: HmiElement) => void;
}) {
  return (
    <Button
      type="button"
      variant="secondary"
      size="sm"
      disabled={disabled}
      draggable={!disabled}
      className="justify-start font-mono text-compact"
      onClick={() => {
        const el = createPaletteElement(paletteKey, canvasWidth, canvasHeight, 40, 40);
        if (el) onAdd(el);
      }}
      onDragStart={(e) => {
        if (disabled) return;
        e.dataTransfer.setData("application/x-hmi-widget", paletteKey);
        e.dataTransfer.effectAllowed = "copy";
      }}
    >
      {label}
    </Button>
  );
}

export function HmiPalette({
  disabled,
  canvasWidth,
  canvasHeight,
  onAdd,
}: {
  disabled: boolean;
  canvasWidth: number;
  canvasHeight: number;
  onAdd: (el: HmiElement) => void;
}) {
  return (
    <div className="flex flex-col gap-2">
      <div className="flex flex-col gap-1">
        <p className="text-xs font-medium uppercase text-muted-foreground">Palette</p>
        {HMI_PALETTE_TYPES.map((key) => (
          <PaletteButton
            key={key}
            label={key}
            paletteKey={key}
            disabled={disabled}
            canvasWidth={canvasWidth}
            canvasHeight={canvasHeight}
            onAdd={onAdd}
          />
        ))}
      </div>
      <div className="flex flex-col gap-1">
        <p className="text-xs font-medium uppercase text-muted-foreground">Symbols</p>
        {HMI_SHAPE_PALETTE_TYPES.map((key) => (
          <PaletteButton
            key={key}
            label={shapePaletteLabel(key)}
            paletteKey={key}
            disabled={disabled}
            canvasWidth={canvasWidth}
            canvasHeight={canvasHeight}
            onAdd={onAdd}
          />
        ))}
      </div>
    </div>
  );
}