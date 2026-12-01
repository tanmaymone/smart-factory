import { Suspense, type ReactNode } from "react";
import { FieldLogbookLayout } from "@/components/field/FieldLogbookLayout";

export default function FieldLayout({ children }: { children: ReactNode }) {
  return (
    <Suspense fallback={<p className="px-4 py-6 text-sm text-zinc-400">Loading…</p>}>
      <FieldLogbookLayout>{children}</FieldLogbookLayout>
    </Suspense>
  );
}