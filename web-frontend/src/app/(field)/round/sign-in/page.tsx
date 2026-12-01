import { Suspense } from "react";
import { FieldSignInView } from "@/components/field/FieldSignInView";

export default function RoundSignInPage() {
  return (
    <Suspense fallback={<p className="text-sm text-zinc-400">Loading…</p>}>
      <FieldSignInView />
    </Suspense>
  );
}