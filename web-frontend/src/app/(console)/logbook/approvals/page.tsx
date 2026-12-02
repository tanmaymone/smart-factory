import { Suspense } from "react";
import { LogbookApprovalsConsole } from "@/components/logbook/LogbookApprovalsConsole";
import { ConsoleHeaderFallback } from "@/components/ConsoleHeader";

export default function LogbookApprovalsPage() {
  return (
    <Suspense fallback={<ConsoleHeaderFallback />}>
      <LogbookApprovalsConsole />
    </Suspense>
  );
}