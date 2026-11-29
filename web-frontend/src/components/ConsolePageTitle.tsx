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
      <h1 className="text-xl font-semibold text-slate-100">{children}</h1>
      {aside ? <div className="text-sm text-slate-400">{aside}</div> : null}
    </div>
  );
}