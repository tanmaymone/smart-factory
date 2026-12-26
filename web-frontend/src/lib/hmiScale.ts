export const HMI_SNAP_PX = 8;

export function snapCanvasCoord(value: number): number {
  return Math.round(value / HMI_SNAP_PX) * HMI_SNAP_PX;
}

export function clamp(value: number, min: number, max: number): number {
  return Math.min(max, Math.max(min, value));
}

export function percentPos(
  x: number,
  y: number,
  canvasWidth: number,
  canvasHeight: number,
): { left: string; top: string } {
  return {
    left: `${(x / canvasWidth) * 100}%`,
    top: `${(y / canvasHeight) * 100}%`,
  };
}

export function percentSize(
  width: number,
  height: number,
  canvasWidth: number,
  canvasHeight: number,
): { width: string; height: string } {
  return {
    width: `${(width / canvasWidth) * 100}%`,
    height: `${(height / canvasHeight) * 100}%`,
  };
}