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

export function canReadReports(role: ActorRole | null | undefined): boolean {
  return canReadConsole(role);
}

export function canAdminReports(role: ActorRole | null | undefined): boolean {
  return role === "ONBOARDING_ADMIN";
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