import { HELP_GLOSSARY_COMMAND_ACTIONS } from "@/lib/help/glossary/commandActions";
import { HELP_GLOSSARY_DOMAINS } from "@/lib/help/glossary/domains";
import { HELP_GLOSSARY_ENUMS } from "@/lib/help/glossary/enums";
import type { HelpEntryDefinition } from "@/lib/help/types";

export const HELP_GLOSSARY = {
  ...HELP_GLOSSARY_ENUMS,
  ...HELP_GLOSSARY_DOMAINS,
  ...HELP_GLOSSARY_COMMAND_ACTIONS,
} as const satisfies Record<string, HelpEntryDefinition>;

export type HelpTermId = keyof typeof HELP_GLOSSARY;

export type HelpEntry = HelpEntryDefinition & { readonly id: HelpTermId };

export function getHelpEntry(termId: HelpTermId): HelpEntry {
  const raw = HELP_GLOSSARY[termId];
  return { ...raw, id: termId };
}