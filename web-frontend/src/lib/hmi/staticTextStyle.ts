/** Default matches `text-sm` (14px) in SCADA typography tokens. */
export const DEFAULT_STATIC_TEXT_FONT_SIZE_PX = 14;
export const STATIC_TEXT_FONT_SIZE_MIN = 12;
export const STATIC_TEXT_FONT_SIZE_MAX = 48;

export function resolveStaticTextFontSizePx(value: number | null | undefined): number {
  if (value == null || !Number.isFinite(value)) return DEFAULT_STATIC_TEXT_FONT_SIZE_PX;
  return clampStaticTextFontSizePx(value);
}

export function clampStaticTextFontSizePx(n: number): number {
  return Math.min(
    STATIC_TEXT_FONT_SIZE_MAX,
    Math.max(STATIC_TEXT_FONT_SIZE_MIN, Math.round(n)),
  );
}

export function stepStaticTextFontSizePx(
  current: number | null | undefined,
  delta: number,
): number {
  return clampStaticTextFontSizePx(resolveStaticTextFontSizePx(current) + delta);
}