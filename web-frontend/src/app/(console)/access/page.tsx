import { Suspense } from "react";
import { AccessActorsConsole } from "@/components/access/AccessActorsConsole";
import { ConsoleHeaderFallback } from "@/components/ConsoleHeader";

export default function AccessPage() {
  return (
    <Suspense fallback={<ConsoleHeaderFallback />}>
      <AccessActorsConsole />
    </Suspense>
  );
}