import { Suspense } from "react";
import { LogbookMonitorConsole } from "@/components/logbook/LogbookMonitorConsole";
import { ConsoleHeaderFallback } from "@/components/ConsoleHeader";

export default function LogbookMonitorPage() {
  return (
    <Suspense fallback={<ConsoleHeaderFallback />}>
      <LogbookMonitorConsole />
    </Suspense>
  );
}