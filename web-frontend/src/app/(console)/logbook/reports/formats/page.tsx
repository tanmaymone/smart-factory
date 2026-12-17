import { Suspense } from "react";
import { ReportFormatWizard } from "@/components/logbook/ReportFormatWizard";
import { ConsoleHeaderFallback } from "@/components/ConsoleHeader";

export default function ReportFormatsPage() {
  return (
    <Suspense fallback={<ConsoleHeaderFallback />}>
      <ReportFormatWizard />
    </Suspense>
  );
}