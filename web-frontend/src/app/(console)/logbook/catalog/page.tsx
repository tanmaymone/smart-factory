import { Suspense } from "react";
import { LogbookCatalogConsole } from "@/components/logbook/LogbookCatalogConsole";
import { ConsoleHeaderFallback } from "@/components/ConsoleHeader";

export default function LogbookCatalogPage() {
  return (
    <Suspense fallback={<ConsoleHeaderFallback />}>
      <LogbookCatalogConsole />
    </Suspense>
  );
}