import { isGroupCondition, isPredicateCondition } from "@/lib/recipeRuleAst";
import type { RuleCondition } from "@/lib/recipeTypes";

export type PredicateRef = Extract<RuleCondition, { type: "PREDICATE" }>;

function collectPredicates(node: RuleCondition, out: PredicateRef[]): void {
  if (isPredicateCondition(node)) {
    out.push(node);
    return;
  }
  if (isGroupCondition(node)) {
    for (const child of node.conditions) {
      collectPredicates(child, out);
    }
  }
}

export function collectReferencedTagCodes(
  condition: RuleCondition | null | undefined,
): string[] {
  if (condition == null) return [];
  const predicates: PredicateRef[] = [];
  collectPredicates(condition, predicates);
  const tags = new Set<string>();
  for (const p of predicates) {
    const code = p.tagCode?.trim();
    if (code) tags.add(code);
  }
  return [...tags].sort((a, b) => a.localeCompare(b, undefined, { sensitivity: "base" }));
}

export function predicatesByTagCode(
  condition: RuleCondition | null | undefined,
): Map<string, PredicateRef[]> {
  const map = new Map<string, PredicateRef[]>();
  if (condition == null) return map;
  const predicates: PredicateRef[] = [];
  collectPredicates(condition, predicates);
  for (const p of predicates) {
    const code = p.tagCode?.trim();
    if (!code) continue;
    const list = map.get(code) ?? [];
    list.push(p);
    map.set(code, list);
  }
  return map;
}