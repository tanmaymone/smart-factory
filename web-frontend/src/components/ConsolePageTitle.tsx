import type { ReactNode } from "react";

export function ConsolePageTitle({
  children,
  aside,
}: {
  children: ReactNode;
  aside?: ReactNode;
}) {
  return (
    <div className="flex flex-wrap items-end justify-between gap-2">
      <h1 className="font-display text-2xl font-semibold uppercase tracking-wide text-foreground">
        {children}
      </h1>
      {aside ? <div className="text-sm text-muted-foreground">{aside}</div> : null}
    </div>
  );
}