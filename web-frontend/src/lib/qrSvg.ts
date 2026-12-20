import { BarcodeFormat, QRCodeWriter } from "@zxing/library";

const writer = new QRCodeWriter();

export type QrSvgResult =
  | { ok: true; svgMarkup: string }
  | { ok: false; reason: "EMPTY" | "TOO_LONG" };

export function enrollmentUrlToQrSvg(url: string, size = 256): QrSvgResult {
  const trimmed = url.trim();
  if (!trimmed) return { ok: false, reason: "EMPTY" };
  try {
    const matrix = writer.encode(trimmed, BarcodeFormat.QR_CODE, size, size, new Map());
    const dim = matrix.getWidth();
    const cell = Math.max(1, Math.floor(size / dim));
    const quiet = 4;
    const total = (dim + quiet * 2) * cell;
    let rects = "";
    for (let y = 0; y < dim; y++) {
      for (let x = 0; x < dim; x++) {
        if (matrix.get(x, y)) {
          rects += `<rect x="${(x + quiet) * cell}" y="${(y + quiet) * cell}" width="${cell}" height="${cell}" fill="#000"/>`;
        }
      }
    }
    const svgMarkup = `<svg xmlns="http://www.w3.org/2000/svg" width="${total}" height="${total}" viewBox="0 0 ${total} ${total}"><rect width="100%" height="100%" fill="#fff"/>${rects}</svg>`;
    return { ok: true, svgMarkup };
  } catch {
    return { ok: false, reason: "TOO_LONG" };
  }
}