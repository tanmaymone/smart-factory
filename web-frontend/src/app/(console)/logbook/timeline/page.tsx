import { Suspense } from "react";
import { LogbookShiftTimelineConsole } from "@/components/logbook/LogbookShiftTimelineConsole";
import { ConsoleHeaderFallback } from "@/components/ConsoleHeader";

export default function LogbookTimelinePage() {
  return (
    <Suspense fallback={<ConsoleHeaderFallback />}>
      <LogbookShiftTimelineConsole />
    </Suspense>
  );
}