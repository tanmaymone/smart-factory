import { Suspense } from "react";
import { LogbookAuditConsole } from "@/components/logbook/LogbookAuditConsole";
import { ConsoleHeaderFallback } from "@/components/ConsoleHeader";

export default function LogbookAuditPage() {
  return (
    <Suspense fallback={<ConsoleHeaderFallback />}>
      <LogbookAuditConsole />
    </Suspense>
  );
}