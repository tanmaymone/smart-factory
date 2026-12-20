import type {
  ExecutionLogPage,
  LiveSignalsResponse,
  LiveToggleRequest,
  LiveToggleResponse,
  RecipeCreateRequest,
  RecipeErrorResponse,
  RecipeResponse,
  RecipeUpdateRequest,
  RecipeVersionCreateRequest,
  RecipeVersionDetailResponse,
  RecipeVersionSummaryResponse,
  RecipeVersionUpdateRequest,
} from "@/lib/recipeTypes";

const fetchInit: RequestInit = { credentials: "same-origin", cache: "no-store" };

export type RecipeApiError = RecipeErrorResponse & { status: number };

export function parseRecipeError(payload: unknown): RecipeErrorResponse {
  if (payload == null || typeof payload !== "object") {
    return { code: "UNKNOWN", message: "Recipe request failed", fieldErrors: [] };
  }
  const body = payload as Partial<RecipeErrorResponse>;
  return {
    code: typeof body.code === "string" ? body.code : "UNKNOWN",
    message: typeof body.message === "string" ? body.message : "Recipe request failed",
    fieldErrors: Array.isArray(body.fieldErrors)
      ? body.fieldErrors.filter(
          (item): item is { field: string; message: string } =>
            item != null &&
            typeof item === "object" &&
            typeof (item as { field?: unknown }).field === "string" &&
            typeof (item as { message?: unknown }).message === "string",
        )
      : [],
  };
}

async function recipeRequest<T>(path: string, init?: RequestInit): Promise<T> {
  const response = await fetch(path, { ...fetchInit, ...init });
  if (response.status === 204) {
    return undefined as T;
  }
  const payload: unknown = await response.json().catch(() => null);
  if (!response.ok) {
    throw Object.assign(new Error(parseRecipeError(payload).message), {
      ...parseRecipeError(payload),
      status: response.status,
    } satisfies RecipeApiError);
  }
  return payload as T;
}

export function listRecipes(siteId: string, lineId: string): Promise<RecipeResponse[]> {
  const params = new URLSearchParams({ siteId, lineId });
  return recipeRequest(`/api/recipes?${params}`);
}

export function createRecipe(body: RecipeCreateRequest): Promise<RecipeResponse> {
  return recipeRequest("/api/recipes", {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify(body),
  });
}

export function updateRecipe(recipeId: string, body: RecipeUpdateRequest): Promise<RecipeResponse> {
  return recipeRequest(`/api/recipes/${recipeId}`, {
    method: "PUT",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify(body),
  });
}

export function listRecipeVersions(recipeId: string): Promise<RecipeVersionSummaryResponse[]> {
  return recipeRequest(`/api/recipes/${recipeId}/versions`);
}

export function createRecipeVersion(
  recipeId: string,
  body: RecipeVersionCreateRequest,
): Promise<RecipeVersionDetailResponse> {
  return recipeRequest(`/api/recipes/${recipeId}/versions`, {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify(body),
  });
}

export function fetchRecipeVersionDetail(versionId: string): Promise<RecipeVersionDetailResponse> {
  return recipeRequest(`/api/recipes/versions/${versionId}`);
}

export function updateRecipeVersion(
  versionId: string,
  body: RecipeVersionUpdateRequest,
): Promise<RecipeVersionDetailResponse> {
  return recipeRequest(`/api/recipes/versions/${versionId}`, {
    method: "PUT",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify(body),
  });
}

export function approveRecipeVersion(versionId: string): Promise<RecipeVersionDetailResponse> {
  return recipeRequest(`/api/recipes/versions/${versionId}/approve`, { method: "POST" });
}

export function archiveRecipeVersion(versionId: string): Promise<RecipeVersionDetailResponse> {
  return recipeRequest(`/api/recipes/versions/${versionId}/archive`, { method: "POST" });
}

export function toggleRecipeLive(
  recipeId: string,
  body: LiveToggleRequest,
): Promise<LiveToggleResponse> {
  return recipeRequest(`/api/recipes/${recipeId}/live`, {
    method: "PUT",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify(body),
  });
}

export function listRecipeExecutions(
  recipeId: string,
  page = 0,
  size = 20,
  outcome?: string,
): Promise<ExecutionLogPage> {
  const params = new URLSearchParams({ page: String(page), size: String(size) });
  if (outcome) {
    params.set("outcome", outcome);
  }
  return recipeRequest(`/api/recipes/${recipeId}/executions?${params}`);
}

export function fetchLiveRecipeSignals(
  siteId: string,
  lineId: string,
): Promise<LiveSignalsResponse> {
  const params = new URLSearchParams({ siteId, lineId });
  return recipeRequest(`/api/recipes/signals/live?${params}`);
}