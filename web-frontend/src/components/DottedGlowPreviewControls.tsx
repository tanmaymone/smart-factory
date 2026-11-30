"use client";

import { useEffect, useState } from "react";

export function DottedGlowPreviewControls() {
  const [htmlDark, setHtmlDark] = useState(false);

  useEffect(() => {
    const root = document.documentElement;
    const sync = () => setHtmlDark(root.classList.contains("dark"));
    sync();
    const mo = new MutationObserver(sync);
    mo.observe(root, { attributes: true, attributeFilter: ["class"] });
    return () => mo.disconnect();
  }, []);

  const toggleHtmlDark = () => {
    const root = document.documentElement;
    const next = !root.classList.contains("dark");
    root.classList.toggle("dark", next);
    root.classList.toggle("light", !next);
    setHtmlDark(next);
  };

  return (
    <div className="flex flex-wrap items-center gap-3">
      <button
        type="button"
        onClick={toggleHtmlDark}
        className="rounded-md border border-border bg-card px-3 py-1.5 text-sm text-foreground hover:bg-accent"
      >
        {htmlDark ? "Remove dark on <html> (canvas light vars)" : "Add dark on <html> (canvas dark vars)"}
      </button>
      <p className="text-sm text-muted-foreground">
        Canvas colors follow <code className="font-mono">document.documentElement</code> only,
        not nested <code className="font-mono">.dark</code> wrappers.
      </p>
    </div>
  );
}