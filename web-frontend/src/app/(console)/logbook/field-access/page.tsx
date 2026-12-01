import { Suspense } from "react";
import { LogbookFieldAccessConsole } from "@/components/logbook/LogbookFieldAccessConsole";
import { ConsoleHeaderFallback } from "@/components/ConsoleHeader";

export default function LogbookFieldAccessPage() {
  return (
    <Suspense fallback={<ConsoleHeaderFallback />}>
      <LogbookFieldAccessConsole />
    </Suspense>
  );
}