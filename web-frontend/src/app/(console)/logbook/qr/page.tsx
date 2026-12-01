import { Suspense } from "react";
import { LogbookQrConsole } from "@/components/logbook/LogbookQrConsole";
import { ConsoleHeaderFallback } from "@/components/ConsoleHeader";

export default function LogbookQrPage() {
  return (
    <Suspense fallback={<ConsoleHeaderFallback />}>
      <LogbookQrConsole />
    </Suspense>
  );
}