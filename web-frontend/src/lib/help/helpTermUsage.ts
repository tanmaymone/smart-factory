import type { HelpTermId } from "@/lib/help/glossary";
import { HELP_GLOSSARY } from "@/lib/help/glossary";

/** Glossary ids intentionally reserved for future recipes UI rewrite (no `(i)` yet). */
export const HELP_RESERVED_TERM_PREFIX = "recipes.reserved.";

export const HELP_USED_TERM_IDS: HelpTermId[] = Object.keys(HELP_GLOSSARY).filter(
  (key) => !key.startsWith(HELP_RESERVED_TERM_PREFIX),
) as HelpTermId[];