import type {
  AiBatchSuggestionPageResponse,
  AiBatchSuggestionResponse,
  BatchAiErrorResponse,
  BatchDriftSnapshotResponse,
  DismissSuggestionRequest,
  GenerateSuggestionRequest,
  GoldenBatchProfileResponse,
} from "@/lib/batchAiTypes";

const fetchInit: RequestInit = { credentials: "same-origin", cache: "no-store" };

export type BatchAiApiError = BatchAiErrorResponse & { status: number };

export function parseBatchAiError(payload: unknown): BatchAiErrorResponse {
  if (payload == null || typeof payload !== "object") {
    return { code: "UNKNOWN", message: "Batch AI request failed", fieldErrors: [] };
  }
  const body = payload as Partial<BatchAiErrorResponse>;
  const details =
    body.details != null && typeof body.details === "object"
      ? (body.details as BatchAiErrorResponse["details"])
      : undefined;
  return {
    code: typeof body.code === "string" ? body.code : "UNKNOWN",
    message: typeof body.message === "string" ? body.message : "Batch AI request failed",
    fieldErrors: Array.isArray(body.fieldErrors)
      ? body.fieldErrors.filter(
          (item): item is { field: string; message: string } =>
            item != null &&
            typeof item === "object" &&
            typeof (item as { field?: unknown }).field === "string" &&
            typeof (item as { message?: unknown }).message === "string",
        )
      : [],
    details,
  };
}

async function batchAiRequest<T>(path: string, init?: RequestInit): Promise<T> {
  const response = await fetch(path, { ...fetchInit, ...init });
  const payload: unknown = await response.json().catch(() => null);
  if (!response.ok) {
    throw Object.assign(new Error(parseBatchAiError(payload).message), {
      ...parseBatchAiError(payload),
      status: response.status,
    } satisfies BatchAiApiError);
  }
  return payload as T;
}

export function listGoldenProfiles(
  recipeVersionId: string,
  activeOnly = false,
  signal?: AbortSignal,
) {
  const params = new URLSearchParams({
    recipeVersionId,
    activeOnly: String(activeOnly),
  });
  return batchAiRequest<GoldenBatchProfileResponse[]>(
    `/api/batch-ai/golden-profiles?${params}`,
    { signal },
  );
}

export function fetchBatchDrift(batchId: string, signal?: AbortSignal) {
  return batchAiRequest<BatchDriftSnapshotResponse>(
    `/api/batch-ai/batches/${encodeURIComponent(batchId)}/drift`,
    { signal },
  );
}

export function listBatchSuggestions(
  batchId: string,
  input?: { status?: string; page?: number; size?: number },
  signal?: AbortSignal,
) {
  const params = new URLSearchParams();
  if (input?.status) params.set("status", input.status);
  params.set("page", String(input?.page ?? 0));
  params.set("size", String(input?.size ?? 20));
  return batchAiRequest<AiBatchSuggestionPageResponse>(
    `/api/batch-ai/batches/${encodeURIComponent(batchId)}/suggestions?${params}`,
    { signal },
  );
}

export function generateBatchSuggestion(
  batchId: string,
  body?: GenerateSuggestionRequest,
  signal?: AbortSignal,
) {
  return batchAiRequest<AiBatchSuggestionResponse>(
    `/api/batch-ai/batches/${encodeURIComponent(batchId)}/suggestions`,
    {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify(body ?? {}),
      signal,
    },
  );
}

export function dismissBatchSuggestion(
  suggestionId: string,
  body: DismissSuggestionRequest,
  signal?: AbortSignal,
) {
  return batchAiRequest<AiBatchSuggestionResponse>(
    `/api/batch-ai/suggestions/${encodeURIComponent(suggestionId)}/dismiss`,
    {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify(body),
      signal,
    },
  );
}