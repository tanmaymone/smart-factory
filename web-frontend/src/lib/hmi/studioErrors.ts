import { HmiApiError } from "@/lib/hmiTypes";

export type HmiWriteRouteKind = "draft" | "background" | "screen" | "version" | "publish";

export function parseElementIndexFromField(field: string): number | null {
  const m = /^elements\[(\d+)\]/.exec(field);
  return m ? Number(m[1]) : null;
}

export function isHmiWriteForbidden(err: unknown): err is HmiApiError {
  return err instanceof HmiApiError && err.status === 403 && err.body.code === "FORBIDDEN";
}

export function formatPublishErrors(err: HmiApiError): { messages: string[]; elementIndex: number | null } {
  const messages =
    err.body.fieldErrors.length > 0
      ? err.body.fieldErrors.map((f) => `${err.body.code}: ${f.field} — ${f.message}`)
      : [`${err.body.code}: ${err.body.message}`];
  let elementIndex: number | null = null;
  for (const f of err.body.fieldErrors) {
    const idx = parseElementIndexFromField(f.field);
    if (idx != null) {
      elementIndex = idx;
      break;
    }
  }
  return { messages, elementIndex };
}