import { Suspense } from "react";
import { LogbookAssignmentsConsole } from "@/components/logbook/LogbookAssignmentsConsole";
import { ConsoleHeaderFallback } from "@/components/ConsoleHeader";

export default function LogbookAssignmentsPage() {
  return (
    <Suspense fallback={<ConsoleHeaderFallback />}>
      <LogbookAssignmentsConsole />
    </Suspense>
  );
}