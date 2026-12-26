export type ClientPoint = { clientX: number; clientY: number };

export type CanvasRect = {
  left: number;
  top: number;
  width: number;
  height: number;
};

export function clientToCanvas(
  point: ClientPoint,
  rect: CanvasRect,
  canvasWidth: number,
  canvasHeight: number,
): { x: number; y: number } {
  if (rect.width <= 0 || rect.height <= 0) {
    return { x: 0, y: 0 };
  }
  const x = ((point.clientX - rect.left) / rect.width) * canvasWidth;
  const y = ((point.clientY - rect.top) / rect.height) * canvasHeight;
  return { x, y };
}

export function canvasToClient(
  canvasX: number,
  canvasY: number,
  rect: CanvasRect,
  canvasWidth: number,
  canvasHeight: number,
): { clientX: number; clientY: number } {
  const clientX = rect.left + (canvasX / canvasWidth) * rect.width;
  const clientY = rect.top + (canvasY / canvasHeight) * rect.height;
  return { clientX, clientY };
}

export function roundCanvasPoint(x: number, y: number): { x: number; y: number } {
  return { x: Math.round(x), y: Math.round(y) };
}