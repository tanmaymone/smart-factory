import type { HelpTermId } from "@/lib/help/glossary";

/** Definitions stay visible (subtle) when Help Mode is off. */
export const HIGH_RISK_HELP_TERM_IDS = new Set<HelpTermId>([
  "write.governed-modal",
  "write.submit-command",
  "write.request-approval",
  "write.critical-approval",
  "write.confirm-interlock",
  "live.column.write",
  "approvals.approve-dispatch",
  "approvals.reject-write",
  "write.pending-approval",
  "approvals.maker-checker",
  "approvals.page.title",
  "registry.critical",
  "registry.commission-activate",
  "registry.commission-activate-anyway",
  "registry.delete-tag",
  "registry.scope-delete",
  "access.disable-actor",
  "logbook.approve-correction",
  "logbook.submit-readings",
  "recipes.approve-version",
  "recipes.live-toggle",
  "recipes.disarm",
  "hmi.publish-screen",
  "field.biometric-unlock",
  "shell.edge-banner",
  "shell.edge-dropped",
  "enum.edge-health.OFFLINE",
  "enum.edge-health.SECURITY_REJECTED",
  "enum.edge-health.BACKOFF",
  "logbook.field.webauthn-stepup",
  "onboarding.security-mode",
]);

export function isHighRiskHelpTerm(termId: HelpTermId): boolean {
  return HIGH_RISK_HELP_TERM_IDS.has(termId);
}

export function isHighRiskHelpGroup(termIds: readonly HelpTermId[]): boolean {
  return termIds.some((id) => isHighRiskHelpTerm(id));
}