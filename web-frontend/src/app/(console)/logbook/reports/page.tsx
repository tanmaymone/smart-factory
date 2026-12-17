import { Suspense } from "react";
import { AreaReportConsole } from "@/components/logbook/AreaReportConsole";
import { ConsoleHeaderFallback } from "@/components/ConsoleHeader";

export default function AreaReportsPage() {
  return (
    <Suspense fallback={<ConsoleHeaderFallback />}>
      <AreaReportConsole />
    </Suspense>
  );
}