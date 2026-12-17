import type { ActorRole } from "@/lib/types";

export function canWriteCommands(role: ActorRole | null | undefined): boolean {
  return role === "OPERATOR" || role === "SUPERVISOR";
}

export function canApproveCriticalWrites(role: ActorRole | null | undefined): boolean {
  return role === "SUPERVISOR" || role === "ONBOARDING_ADMIN";
}

export function canManageRegistry(role: ActorRole | null | undefined): boolean {
  return role === "ONBOARDING_ADMIN";
}

export function canManageActors(role: ActorRole | null | undefined): boolean {
  return role === "ONBOARDING_ADMIN";
}

export function canRunOnboardingProbe(role: ActorRole | null | undefined): boolean {
  return role === "ONBOARDING_ADMIN";
}

export function canReadConsole(role: ActorRole | null | undefined): boolean {
  return (
    role === "VIEWER" ||
    role === "OPERATOR" ||
    role === "SUPERVISOR" ||
    role === "ONBOARDING_ADMIN"
  );
}

export function canReadLogbook(role: ActorRole | null | undefined): boolean {
  return canReadConsole(role);
}

export function canReadReports(role: ActorRole | null | undefined): boolean {
  return canReadConsole(role);
}

export function canWriteLogbook(role: ActorRole | null | undefined): boolean {
  return role === "OPERATOR" || role === "SUPERVISOR";
}

export function canAdminLogbook(role: ActorRole | null | undefined): boolean {
  return role === "ONBOARDING_ADMIN";
}

export function canAdminReports(role: ActorRole | null | undefined): boolean {
  return canAdminLogbook(role);
}

export function canApproveLogbookCorrection(role: ActorRole | null | undefined): boolean {
  return role === "ONBOARDING_ADMIN";
}

export function canRequestLogbookCorrection(role: ActorRole | null | undefined): boolean {
  return role === "OPERATOR" || role === "SUPERVISOR";
}

export function canReadRecipes(role: ActorRole | null | undefined): boolean {
  return canReadConsole(role);
}

export function canWriteRecipes(role: ActorRole | null | undefined): boolean {
  return role === "SUPERVISOR" || role === "ONBOARDING_ADMIN";
}

export function canApproveRecipes(role: ActorRole | null | undefined): boolean {
  return role === "ONBOARDING_ADMIN";
}

export function canWriteAutomationPolicy(role: ActorRole | null | undefined): boolean {
  return role === "SUPERVISOR" || role === "ONBOARDING_ADMIN";
}

export function canOperateBatches(role: ActorRole | null | undefined): boolean {
  return role === "OPERATOR" || role === "SUPERVISOR";
}

export function canReadBatchAi(role: ActorRole | null | undefined): boolean {
  return canReadConsole(role);
}

export function canOperateBatchAi(role: ActorRole | null | undefined): boolean {
  return role === "OPERATOR" || role === "SUPERVISOR";
}

export function canAdminBatchAi(role: ActorRole | null | undefined): boolean {
  return role === "ONBOARDING_ADMIN";
}

export function canReadHmi(role: ActorRole | null | undefined): boolean {
  return canReadConsole(role);
}

export function canWriteHmi(role: ActorRole | null | undefined): boolean {
  return role === "SUPERVISOR" || role === "ONBOARDING_ADMIN";
}

export function canPublishHmi(role: ActorRole | null | undefined): boolean {
  return role === "ONBOARDING_ADMIN";
}

export function canReadShiftReports(role: ActorRole | null | undefined): boolean {
  return canReadConsole(role);
}

export function canAdminShiftReports(role: ActorRole | null | undefined): boolean {
  return role === "ONBOARDING_ADMIN";
}