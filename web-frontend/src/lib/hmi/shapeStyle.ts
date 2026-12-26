export type HmiNormPoint = { x: number; y: number };

export type HmiTriangleVerts = [HmiNormPoint, HmiNormPoint, HmiNormPoint];

export const HMI_STROKE_WIDTH_MIN = 1;
export const HMI_STROKE_WIDTH_MAX = 24;
export const DEFAULT_SHAPE_STROKE_WIDTH = 2;
export const DEFAULT_SHAPE_ROTATION_DEG = 0;

export const DEFAULT_TRIANGLE_VERTS: HmiTriangleVerts = [
  { x: 0.5, y: 0 },
  { x: 1, y: 1 },
  { x: 0, y: 1 },
];

export function clampStrokeWidth(n: number | null | undefined): number {
  if (n == null || !Number.isFinite(n)) return DEFAULT_SHAPE_STROKE_WIDTH;
  return Math.min(HMI_STROKE_WIDTH_MAX, Math.max(HMI_STROKE_WIDTH_MIN, Math.round(n)));
}

export function clampRotationDeg(n: number | null | undefined): number {
  if (n == null || !Number.isFinite(n)) return 0;
  let r = Math.round(n) % 360;
  if (r > 180) r -= 360;
  if (r < -180) r += 360;
  return r;
}

export function clampNorm(n: number): number {
  return Math.min(1, Math.max(0, n));
}

export function triangleVertsOrDefault(
  verts: HmiTriangleVerts | null | undefined,
): HmiTriangleVerts {
  if (!verts || verts.length !== 3) return DEFAULT_TRIANGLE_VERTS;
  return [
    { x: clampNorm(verts[0].x), y: clampNorm(verts[0].y) },
    { x: clampNorm(verts[1].x), y: clampNorm(verts[1].y) },
    { x: clampNorm(verts[2].x), y: clampNorm(verts[2].y) },
  ];
}

export function isValidTriangleVerts(
  verts: unknown,
): verts is HmiTriangleVerts {
  if (!Array.isArray(verts) || verts.length !== 3) return false;
  return verts.every(
    (p) =>
      p &&
      typeof p === "object" &&
      typeof (p as HmiNormPoint).x === "number" &&
      typeof (p as HmiNormPoint).y === "number" &&
      Number.isFinite((p as HmiNormPoint).x) &&
      Number.isFinite((p as HmiNormPoint).y),
  );
}