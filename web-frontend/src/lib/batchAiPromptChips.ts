import type { RecipePhaseResponse } from "@/lib/recipeTypes";

export type BatchAiPromptChip = { id: string; label: string; text: string };

export function buildBatchAiPromptChips(
  phases: RecipePhaseResponse[],
  currentPhaseId: string | null | undefined,
): BatchAiPromptChip[] {
  const phase =
    phases.find((p) => p.id === currentPhaseId) ??
    phases.find((p) => p.sequenceOrder === 1) ??
    phases[0];
  const phaseLabel = phase?.phaseCode ?? "the active phase";
  const pvNames =
    phase?.targetSetpoints?.map((s) => s.tagCode).filter(Boolean) ?? [];
  const pvPhrase =
    pvNames.length > 0 ? pvNames.join(", ") : "active process values";
  const mvList =
    phase?.allowedManipulatedTags?.length ? phase.allowedManipulatedTags.join(", ") : "allowed manipulated tags";

  return [
    {
      id: "zero-reading",
      label: "Zero / drift sanity",
      text: `During phase ${phaseLabel}, check whether ${pvPhrase} show stuck zero readings or sensor drift versus expected operating range. Flag tags that need mechanical or calibration follow-up only — do not propose automatic writes.`,
    },
    {
      id: "conservative-trim",
      label: "Conservative MV trim",
      text: `For phase ${phaseLabel}, suggest a conservative manual trim on ${mvList} within registry min/max and phase allowed MVs. Human confirmation only; do not enable or request AUTO_COMMAND.`,
    },
    {
      id: "rate-envelope",
      label: "d1/d2 vs envelope",
      text: `Diagnose ${pvPhrase} in phase ${phaseLabel}: compare current d1 and d2 trends against the active golden envelope and recent batch phase summaries. Highlight drift without commanding setpoints.`,
    },
  ];
}