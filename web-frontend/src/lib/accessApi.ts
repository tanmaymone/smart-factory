import type { ActorRole } from "@/lib/types";

export type AccessActorResponse = {
  actorId: string;
  displayName: string;
  role: ActorRole;
  enabled: boolean;
};

const fetchInit: RequestInit = { credentials: "same-origin", cache: "no-store" };

export type AccessErrorResponse = {
  code: string;
  message: string;
  fieldErrors: { field: string; message: string }[];
};

export type ActorUpsertRequest = {
  actorId: string;
  displayName: string;
  role: ActorRole;
  enabled: boolean;
  password?: string;
};

export function parseAccessError(payload: unknown): AccessErrorResponse {
  if (payload == null || typeof payload !== "object") {
    return { code: "UNKNOWN", message: "Access request failed", fieldErrors: [] };
  }
  const body = payload as Partial<AccessErrorResponse>;
  return {
    code: typeof body.code === "string" ? body.code : "UNKNOWN",
    message: typeof body.message === "string" ? body.message : "Access request failed",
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

export async function listActors(signal?: AbortSignal): Promise<AccessActorResponse[]> {
  const response = await fetch("/api/access/actors", { ...fetchInit, signal });
  const payload = await response.json().catch(() => null);
  if (!response.ok) {
    throw Object.assign(new Error("Actors list failed"), {
      ...parseAccessError(payload),
      status: response.status,
    });
  }
  return payload as AccessActorResponse[];
}

export async function upsertActor(
  body: ActorUpsertRequest,
  signal?: AbortSignal,
): Promise<{ actor: AccessActorResponse; created: boolean }> {
  const response = await fetch("/api/access/actors", {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify(body),
    ...fetchInit,
    signal,
  });
  const payload = await response.json().catch(() => null);
  if (!response.ok) {
    throw Object.assign(new Error("Actor save failed"), {
      ...parseAccessError(payload),
      status: response.status,
    });
  }
  return { actor: payload as AccessActorResponse, created: response.status === 201 };
}