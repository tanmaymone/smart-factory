import { Suspense } from "react";
import { BatchesConsole, BatchesConsoleFallback } from "@/components/batch/BatchesConsole";

export default function BatchesPage() {
  return (
    <Suspense fallback={<BatchesConsoleFallback />}>
      <BatchesConsole />
    </Suspense>
  );
}