const GRID_STROKE = "rgba(198, 206, 216, 0.9)";
const GRID_EVERY = 5;

/** Snap step in canvas units. Falls back to the studio default when the field is empty. */
export function hmiGridStep(spacing: number): number {
  if (!Number.isFinite(spacing) || spacing < 1) return 8;
  return spacing;
}

function rulePath(step: number, width: number, height: number): string {
  const parts: string[] = [];
  for (let x = step; x < width; x += step) parts.push(`M${x} 0V${height}`);
  for (let y = step; y < height; y += step) parts.push(`M0 ${y}H${width}`);
  return parts.join("");
}

/** Bright rules every fifth snap step. The fine grey rules are not drawn. */
export function hmiCanvasGridPaths(
  spacing: number,
  canvasWidth: number,
  canvasHeight: number,
): { d: string; stroke: string } {
  const step = hmiGridStep(spacing) * GRID_EVERY;
  return {
    d: rulePath(step, Math.max(1, canvasWidth), Math.max(1, canvasHeight)),
    stroke: GRID_STROKE,
  };
}
