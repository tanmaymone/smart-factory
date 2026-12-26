"use client";

import { isGroupCondition, isPredicateCondition } from "@/lib/recipeRuleAst";
import type { RuleCondition } from "@/lib/recipeTypes";
import { cn } from "@/lib/utils";

function PredicateChip({ node }: { node: Extract<RuleCondition, { type: "PREDICATE" }> }) {
  const tag = node.tagCode?.trim() || "—";
  const metric = node.metric;
  let cmp = "";
  if (node.operator === "BETWEEN") {
    cmp = `between ${node.low ?? "—"} and ${node.high ?? "—"}`;
  } else if (node.operator === "OUTSIDE") {
    cmp = `outside ${node.low ?? "—"}..${node.high ?? "—"}`;
  } else {
    cmp = `${node.operator} ${node.threshold ?? "—"}`;
  }
  return (
    <span className="inline-flex items-center gap-1 rounded border border-border bg-background px-2 py-1 font-mono text-compact tabular-nums">
      <span className="text-cyan-400/90">
        {metric}({tag})
      </span>
      <span className="text-muted-foreground">{cmp}</span>
    </span>
  );
}

function ConditionNode({ node, depth }: { node: RuleCondition; depth: number }) {
  if (isPredicateCondition(node)) {
    return <PredicateChip node={node} />;
  }
  if (isGroupCondition(node)) {
    return (
      <div className={cn("space-y-2", depth > 0 && "rounded border border-border/80 p-2")}>
        <span className="text-xs font-medium uppercase tracking-wide text-muted-foreground">
          {node.type}
        </span>
        <ul className="flex flex-col gap-2">
          {node.conditions.map((child, i) => (
            <li key={`${node.type}-${i}`} className="flex flex-wrap items-center gap-2">
              <ConditionNode node={child} depth={depth + 1} />
            </li>
          ))}
        </ul>
      </div>
    );
  }
  return null;
}

export function RecipeConditionReadOnly({
  condition,
}: {
  condition: RuleCondition | null | undefined;
}) {
  if (!condition) {
    return <p className="text-sm text-muted-foreground">No condition defined.</p>;
  }
  return (
    <div data-testid="recipe-condition-readonly">
      <ConditionNode node={condition} depth={0} />
    </div>
  );
}