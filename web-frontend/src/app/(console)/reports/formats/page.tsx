import { Suspense } from "react";
import {
  ReportFormatWizard,
  ReportFormatWizardFallback,
} from "@/components/report/ReportFormatWizard";

export default function ReportFormatsPage() {
  return (
    <Suspense fallback={<ReportFormatWizardFallback />}>
      <ReportFormatWizard />
    </Suspense>
  );
}