import { Suspense } from "react";
import { LogbookExportConsole } from "@/components/logbook/LogbookExportConsole";
import { ConsoleHeaderFallback } from "@/components/ConsoleHeader";

export default function LogbookExportPage() {
  return (
    <Suspense fallback={<ConsoleHeaderFallback />}>
      <LogbookExportConsole />
    </Suspense>
  );
}