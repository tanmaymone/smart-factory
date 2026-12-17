const MAX_EDGE = 1600;
const JPEG_QUALITY = 0.75;
const SKIP_CANVAS_BYTES = 400_000;

export async function compressEvidenceImage(file: File): Promise<File> {
  if (file.type === "image/jpeg" && file.size <= SKIP_CANVAS_BYTES) {
    return file;
  }
  const bitmap = await createImageBitmap(file);
  const scale = Math.min(1, MAX_EDGE / Math.max(bitmap.width, bitmap.height));
  const width = Math.max(1, Math.round(bitmap.width * scale));
  const height = Math.max(1, Math.round(bitmap.height * scale));
  const canvas = document.createElement("canvas");
  canvas.width = width;
  canvas.height = height;
  const ctx = canvas.getContext("2d");
  if (!ctx) {
    bitmap.close();
    return file;
  }
  ctx.drawImage(bitmap, 0, 0, width, height);
  bitmap.close();
  const blob = await new Promise<Blob | null>((resolve) =>
    canvas.toBlob(resolve, "image/jpeg", JPEG_QUALITY),
  );
  if (!blob) {
    return file;
  }
  const base = file.name.replace(/\.[^.]+$/, "") || "evidence";
  return new File([blob], `${base}.jpg`, { type: "image/jpeg" });
}