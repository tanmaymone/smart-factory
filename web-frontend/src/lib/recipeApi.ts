import type {
  AutoControlReadinessResponse,
  BatchAutomationStatusResponse,
  BatchAutomationToggleRequest,
  QuickRuleRequest,
  QuickRuleResponse,
  RulePromoteRequest,
  RulePromoteResponse,
  BatchCompleteRequest,
  BatchCreateRequest,
  BatchLifecycleNoteRequest,
  BatchLiveSignalsResponse,
  BatchPhaseHistoryResponse,
  BatchPhaseTransitionRequest,
  BatchRunPageResponse,
  BatchRunResponse,
  LineAutomationPolicyRequest,
  LineAutomationPolicyResponse,
  LineProcessProfileResponse,
  LineProcessProfileUpsertRequest,
  ProposalRejectRequest,
  RecipeCommandProposalResponse,
  RecipeCreateRequest,
  RecipeDemoSeedResponse,
  RecipeDemoStatusResponse,
  RecipeErrorResponse,
  RecipePhaseReplaceRequest,
  RecipePhaseRequest,
  RecipePhaseResponse,
  RecipeResponse,
  RecipeRuleExecutionLogPageResponse,
  RecipeRuleRequest,
  RecipeRuleResponse,
  RecipeUpdateRequest,
  RecipeVersionCreateRequest,
  RecipeVersionDetailResponse,
  RecipeVersionUpdateRequest,
  TagProcessSemanticsResponse,
  TagProcessSemanticsUpsertRequest,
  TagSemanticsImportResponse,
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

async function recipeRequest<T>(
  path: string,
  init?: RequestInit,
): Promise<T> {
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

export async function fetchLineProcessProfile(
  siteId: string,
  lineId: string,
  signal?: AbortSignal,
): Promise<LineProcessProfileResponse | null> {
  const response = await fetch(
    `/api/recipes/context/lines/${encodeURIComponent(siteId)}/${encodeURIComponent(lineId)}`,
    { ...fetchInit, signal },
  );
  if (response.status === 404) {
    const payload = await response.json().catch(() => null);
    const err = parseRecipeError(payload);
    if (err.code === "LINE_PROFILE_NOT_FOUND") {
      return null;
    }
    throw Object.assign(new Error(err.message), { ...err, status: 404 });
  }
  if (!response.ok) {
    const payload = await response.json().catch(() => null);
    throw Object.assign(new Error(parseRecipeError(payload).message), {
      ...parseRecipeError(payload),
      status: response.status,
    });
  }
  return (await response.json()) as LineProcessProfileResponse;
}

export function upsertLineProcessProfile(
  siteId: string,
  lineId: string,
  body: LineProcessProfileUpsertRequest,
  signal?: AbortSignal,
) {
  return recipeRequest<LineProcessProfileResponse>(
    `/api/recipes/context/lines/${encodeURIComponent(siteId)}/${encodeURIComponent(lineId)}`,
    {
      method: "PUT",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify(body),
      signal,
    },
  );
}

export function listTagSemantics(siteId: string, lineId: string, signal?: AbortSignal) {
  const params = new URLSearchParams({ siteId, lineId });
  return recipeRequest<TagProcessSemanticsResponse[]>(
    `/api/recipes/context/tags?${params}`,
    { signal },
  );
}

export function fetchTagSemantics(tagId: string, signal?: AbortSignal) {
  return recipeRequest<TagProcessSemanticsResponse>(
    `/api/recipes/context/tags/${encodeURIComponent(tagId)}`,
    { signal },
  );
}

export function upsertTagSemantics(
  tagId: string,
  body: TagProcessSemanticsUpsertRequest,
  signal?: AbortSignal,
) {
  return recipeRequest<TagProcessSemanticsResponse>(
    `/api/recipes/context/tags/${encodeURIComponent(tagId)}`,
    {
      method: "PUT",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify(body),
      signal,
    },
  );
}

export function deleteTagSemantics(tagId: string, signal?: AbortSignal) {
  return recipeRequest<void>(
    `/api/recipes/context/tags/${encodeURIComponent(tagId)}`,
    { method: "DELETE", signal },
  );
}

export async function importTagSemantics(
  siteId: string,
  lineId: string,
  body: string | ArrayBuffer,
  format: "json" | "csv",
  signal?: AbortSignal,
): Promise<TagSemanticsImportResponse> {
  const params = new URLSearchParams({ siteId, lineId });
  const headers: Record<string, string> =
    format === "json"
      ? { "Content-Type": "application/json" }
      : { "Content-Type": "text/csv" };
  const response = await fetch(`/api/recipes/context/tags/import?${params}`, {
    method: "POST",
    headers,
    body,
    ...fetchInit,
    signal,
  });
  const payload: unknown = await response.json().catch(() => null);
  if (!response.ok) {
    throw Object.assign(new Error(parseRecipeError(payload).message), {
      ...parseRecipeError(payload),
      status: response.status,
    });
  }
  return payload as TagSemanticsImportResponse;
}

export async function exportTagSemanticsUrl(
  siteId: string,
  lineId: string,
  format: "csv" | "json",
): Promise<string> {
  const params = new URLSearchParams({ siteId, lineId, format });
  return `/api/recipes/context/tags/export?${params}`;
}

export function listRecipes(siteId: string, lineId: string, signal?: AbortSignal) {
  const params = new URLSearchParams({ siteId, lineId });
  return recipeRequest<RecipeResponse[]>(`/api/recipes?${params}`, { signal });
}

export function fetchRecipeDemoStatus(signal?: AbortSignal) {
  return recipeRequest<RecipeDemoStatusResponse>(`/api/recipes/demo/status`, { signal });
}

export function seedRecipeDemo(siteId: string, lineId: string, signal?: AbortSignal) {
  return recipeRequest<RecipeDemoSeedResponse>(`/api/recipes/demo/seed`, {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify({ siteId, lineId }),
    signal,
  });
}

export function createRecipe(body: RecipeCreateRequest, signal?: AbortSignal) {
  return recipeRequest<RecipeResponse>(`/api/recipes`, {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify(body),
    signal,
  });
}

export function getRecipe(recipeId: string, signal?: AbortSignal) {
  return recipeRequest<RecipeResponse>(`/api/recipes/${encodeURIComponent(recipeId)}`, {
    signal,
  });
}

export function updateRecipe(recipeId: string, body: RecipeUpdateRequest, signal?: AbortSignal) {
  return recipeRequest<RecipeResponse>(`/api/recipes/${encodeURIComponent(recipeId)}`, {
    method: "PUT",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify(body),
    signal,
  });
}

export function fetchRecipeVersionDetail(versionId: string, signal?: AbortSignal) {
  return recipeRequest<RecipeVersionDetailResponse>(
    `/api/recipes/versions/${encodeURIComponent(versionId)}`,
    { signal },
  );
}

export function createRecipeVersion(
  recipeId: string,
  body: RecipeVersionCreateRequest,
  signal?: AbortSignal,
) {
  return recipeRequest<RecipeVersionDetailResponse>(
    `/api/recipes/${encodeURIComponent(recipeId)}/versions`,
    {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify(body),
      signal,
    },
  );
}

export function updateRecipeVersion(
  versionId: string,
  body: RecipeVersionUpdateRequest,
  signal?: AbortSignal,
) {
  return recipeRequest<RecipeVersionDetailResponse>(
    `/api/recipes/versions/${encodeURIComponent(versionId)}`,
    {
      method: "PUT",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify(body),
      signal,
    },
  );
}

export function approveRecipeVersion(versionId: string, signal?: AbortSignal) {
  return recipeRequest<RecipeVersionDetailResponse>(
    `/api/recipes/versions/${encodeURIComponent(versionId)}/approve`,
    { method: "POST", signal },
  );
}

export function archiveRecipeVersion(versionId: string, signal?: AbortSignal) {
  return recipeRequest<RecipeVersionDetailResponse>(
    `/api/recipes/versions/${encodeURIComponent(versionId)}/archive`,
    { method: "POST", signal },
  );
}

export function replaceRecipePhases(
  versionId: string,
  body: RecipePhaseReplaceRequest,
  signal?: AbortSignal,
) {
  return recipeRequest<RecipePhaseResponse[]>(
    `/api/recipes/versions/${encodeURIComponent(versionId)}/phases`,
    {
      method: "PUT",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify(body),
      signal,
    },
  );
}

export function createRecipePhase(
  versionId: string,
  body: RecipePhaseRequest,
  signal?: AbortSignal,
) {
  return recipeRequest<RecipePhaseResponse>(
    `/api/recipes/versions/${encodeURIComponent(versionId)}/phases`,
    {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify(body),
      signal,
    },
  );
}

export function updateRecipePhase(
  versionId: string,
  phaseId: string,
  body: RecipePhaseRequest,
  signal?: AbortSignal,
) {
  return recipeRequest<RecipePhaseResponse>(
    `/api/recipes/versions/${encodeURIComponent(versionId)}/phases/${encodeURIComponent(phaseId)}`,
    {
      method: "PUT",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify(body),
      signal,
    },
  );
}

export function listRecipeRules(versionId: string, signal?: AbortSignal) {
  return recipeRequest<RecipeRuleResponse[]>(
    `/api/recipes/versions/${encodeURIComponent(versionId)}/rules`,
    { signal },
  );
}

export function createRecipeRule(
  versionId: string,
  body: RecipeRuleRequest,
  signal?: AbortSignal,
) {
  return recipeRequest<RecipeRuleResponse>(
    `/api/recipes/versions/${encodeURIComponent(versionId)}/rules`,
    {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify(body),
      signal,
    },
  );
}

export function updateRecipeRule(
  versionId: string,
  ruleId: string,
  body: RecipeRuleRequest,
  signal?: AbortSignal,
) {
  return recipeRequest<RecipeRuleResponse>(
    `/api/recipes/versions/${encodeURIComponent(versionId)}/rules/${encodeURIComponent(ruleId)}`,
    {
      method: "PUT",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify(body),
      signal,
    },
  );
}

export function deleteRecipeRule(versionId: string, ruleId: string, signal?: AbortSignal) {
  return recipeRequest<void>(
    `/api/recipes/versions/${encodeURIComponent(versionId)}/rules/${encodeURIComponent(ruleId)}`,
    { method: "DELETE", signal },
  );
}

export function fetchLineAutomationPolicy(
  siteId: string,
  lineId: string,
  signal?: AbortSignal,
) {
  return recipeRequest<LineAutomationPolicyResponse>(
    `/api/recipes/automation-policy/${encodeURIComponent(siteId)}/${encodeURIComponent(lineId)}`,
    { signal },
  );
}

export function putLineAutomationPolicy(
  siteId: string,
  lineId: string,
  body: LineAutomationPolicyRequest,
  signal?: AbortSignal,
) {
  return recipeRequest<LineAutomationPolicyResponse>(
    `/api/recipes/automation-policy/${encodeURIComponent(siteId)}/${encodeURIComponent(lineId)}`,
    {
      method: "PUT",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify(body),
      signal,
    },
  );
}

export function listBatches(
  input: { siteId: string; lineId: string; page?: number; size?: number },
  signal?: AbortSignal,
) {
  const params = new URLSearchParams({
    siteId: input.siteId,
    lineId: input.lineId,
    page: String(input.page ?? 0),
    size: String(input.size ?? 50),
  });
  return recipeRequest<BatchRunPageResponse>(`/api/batches?${params}`, { signal });
}

export function createBatch(body: BatchCreateRequest, signal?: AbortSignal) {
  return recipeRequest<BatchRunResponse>(`/api/batches`, {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify(body),
    signal,
  });
}

export function getBatch(batchId: string, signal?: AbortSignal) {
  return recipeRequest<BatchRunResponse>(`/api/batches/${encodeURIComponent(batchId)}`, {
    signal,
  });
}

export function startBatch(batchId: string, body?: BatchLifecycleNoteRequest, signal?: AbortSignal) {
  return recipeRequest<BatchRunResponse>(`/api/batches/${encodeURIComponent(batchId)}/start`, {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify(body ?? { notes: null }),
    signal,
  });
}

export function pauseBatch(batchId: string, body?: BatchLifecycleNoteRequest, signal?: AbortSignal) {
  return recipeRequest<BatchRunResponse>(`/api/batches/${encodeURIComponent(batchId)}/pause`, {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify(body ?? { notes: null }),
    signal,
  });
}

export function resumeBatch(batchId: string, body?: BatchLifecycleNoteRequest, signal?: AbortSignal) {
  return recipeRequest<BatchRunResponse>(`/api/batches/${encodeURIComponent(batchId)}/resume`, {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify(body ?? { notes: null }),
    signal,
  });
}

export function completeBatch(batchId: string, body: BatchCompleteRequest, signal?: AbortSignal) {
  return recipeRequest<BatchRunResponse>(`/api/batches/${encodeURIComponent(batchId)}/complete`, {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify(body),
    signal,
  });
}

export function abortBatch(batchId: string, body?: BatchLifecycleNoteRequest, signal?: AbortSignal) {
  return recipeRequest<BatchRunResponse>(`/api/batches/${encodeURIComponent(batchId)}/abort`, {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify(body ?? { notes: null }),
    signal,
  });
}

export function transitionBatchPhase(
  batchId: string,
  body: BatchPhaseTransitionRequest,
  signal?: AbortSignal,
) {
  return recipeRequest<BatchRunResponse>(
    `/api/batches/${encodeURIComponent(batchId)}/phases/transition`,
    {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify(body),
      signal,
    },
  );
}

export function listBatchPhaseHistory(batchId: string, signal?: AbortSignal) {
  return recipeRequest<BatchPhaseHistoryResponse[]>(
    `/api/batches/${encodeURIComponent(batchId)}/phase-history`,
    { signal },
  );
}

export function fetchBatchLiveSignals(batchId: string, signal?: AbortSignal) {
  return recipeRequest<BatchLiveSignalsResponse>(
    `/api/batches/${encodeURIComponent(batchId)}/signals/live`,
    { signal },
  );
}

export function fetchBatchAutomationStatus(batchId: string, signal?: AbortSignal) {
  return recipeRequest<BatchAutomationStatusResponse>(
    `/api/batches/${encodeURIComponent(batchId)}/automation`,
    { signal },
  );
}

export function fetchBatchAutomationReadiness(batchId: string, signal?: AbortSignal) {
  return recipeRequest<AutoControlReadinessResponse>(
    `/api/batches/${encodeURIComponent(batchId)}/automation-readiness`,
    { signal },
  );
}

export function putBatchAutomation(
  batchId: string,
  body: BatchAutomationToggleRequest,
  signal?: AbortSignal,
) {
  return recipeRequest<BatchAutomationStatusResponse>(
    `/api/batches/${encodeURIComponent(batchId)}/automation`,
    {
      method: "PUT",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify(body),
      signal,
    },
  );
}

export function listBatchProposals(
  batchId: string,
  status?: string,
  signal?: AbortSignal,
) {
  const params = status ? `?status=${encodeURIComponent(status)}` : "";
  return recipeRequest<RecipeCommandProposalResponse[]>(
    `/api/batches/${encodeURIComponent(batchId)}/proposals${params}`,
    { signal },
  );
}

export function rejectBatchProposal(
  batchId: string,
  proposalId: string,
  body: ProposalRejectRequest,
  signal?: AbortSignal,
) {
  return recipeRequest<RecipeCommandProposalResponse>(
    `/api/batches/${encodeURIComponent(batchId)}/proposals/${encodeURIComponent(proposalId)}/reject`,
    {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify(body),
      signal,
    },
  );
}

export function runRecipeBacktest(
  versionId: string,
  batchRunId: string,
  signal?: AbortSignal,
) {
  const params = new URLSearchParams({ batchRunId });
  return recipeRequest<{ versionId: string; batchRunId: string; shadowOnly: boolean }>(
    `/api/recipes/versions/${encodeURIComponent(versionId)}/backtest?${params}`,
    { method: "POST", signal },
  );
}

export function promoteRecipeRule(
  versionId: string,
  ruleId: string,
  body: RulePromoteRequest,
  signal?: AbortSignal,
) {
  return recipeRequest<RulePromoteResponse>(
    `/api/recipes/versions/${encodeURIComponent(versionId)}/rules/${encodeURIComponent(ruleId)}/promote`,
    {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify(body),
      signal,
    },
  );
}

export function createQuickRule(body: QuickRuleRequest, signal?: AbortSignal) {
  return recipeRequest<QuickRuleResponse>(`/api/recipes/quick-rules`, {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify(body),
    signal,
  });
}

export function listBatchRuleExecutions(
  batchId: string,
  input?: { page?: number; size?: number },
  signal?: AbortSignal,
) {
  const params = new URLSearchParams();
  params.set("page", String(input?.page ?? 0));
  params.set("size", String(input?.size ?? 100));
  return recipeRequest<RecipeRuleExecutionLogPageResponse>(
    `/api/batches/${encodeURIComponent(batchId)}/rule-executions?${params}`,
    { signal },
  );
}