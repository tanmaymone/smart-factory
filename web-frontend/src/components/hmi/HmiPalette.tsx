"use client";

import { Button } from "@/components/ui/button";
import { HmiCollapsibleSection } from "@/components/hmi/HmiCollapsibleSection";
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
  pinSectionsOpen = false,
}: {
  disabled: boolean;
  canvasWidth: number;
  canvasHeight: number;
  onAdd: (el: HmiElement) => void;
  /** Design focus: keep Palette and Symbols visible and non-collapsible. */
  pinSectionsOpen?: boolean;
}) {
  const sectionProps = pinSectionsOpen
    ? ({ expanded: true, collapsible: false } as const)
    : ({ defaultExpanded: false } as const);

  return (
    <div className="flex flex-col gap-2">
      <HmiCollapsibleSection title="Palette" sectionId="hmi-palette-widgets" {...sectionProps}>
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
      </HmiCollapsibleSection>
      <HmiCollapsibleSection title="Symbols" sectionId="hmi-palette-symbols" {...sectionProps}>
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
      </HmiCollapsibleSection>
    </div>
  );
}