import { type ResolvedEntityLabels } from "@/lib/entityLabels";
import { onboardingStepLabels } from "@/lib/onboardingStep1";
import { cn } from "@/lib/utils";
import { Check } from "lucide-react";

export function OnboardingStepper({
  step,
  disabled,
  entityLabels,
}: {
  step: 1 | 2 | 3 | 4;
  disabled?: boolean;
  entityLabels: ResolvedEntityLabels;
}) {
  const labels = onboardingStepLabels(entityLabels);

  return (
    <ol className="flex w-full flex-wrap items-center gap-y-2">
      {labels.map((label, index) => {
        const number = (index + 1) as 1 | 2 | 3 | 4;
        const completed = number < step;
        const active = number === step;
        const upcoming = number > step;
        return (
          <li key={label} className="flex min-w-0 flex-1 items-center last:flex-none">
            <span
              className={cn(
                "flex min-w-0 items-center gap-2",
                upcoming && "text-muted-foreground",
                disabled && "opacity-60",
              )}
              aria-current={active ? "step" : undefined}
              aria-disabled={upcoming || undefined}
            >
              <span
                className={cn(
                  "font-display flex h-6 w-6 shrink-0 items-center justify-center rounded-sm border text-sm font-medium tabular-nums",
                  completed && "border-border bg-muted text-foreground",
                  active && "border-primary bg-muted text-foreground",
                  upcoming && "border-border bg-background text-muted-foreground",
                )}
              >
                {completed ? (
                  <Check className="h-3.5 w-3.5 text-[#22C55E]" aria-hidden />
                ) : (
                  number
                )}
              </span>
              <span
                className={cn(
                  "truncate text-sm font-medium",
                  active && "text-foreground",
                  completed && "text-muted-foreground",
                  upcoming && "text-muted-foreground",
                )}
              >
                {label}
              </span>
            </span>
            {index < labels.length - 1 ? (
              <span
                className={cn(
                  "mx-2 hidden h-px min-w-4 flex-1 bg-accent sm:block",
                  completed && "bg-border",
                )}
                aria-hidden
              />
            ) : null}
          </li>
        );
      })}
    </ol>
  );
}