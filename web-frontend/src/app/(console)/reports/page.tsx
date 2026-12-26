import { Suspense } from "react";
import {
  AreaReportConsole,
  AreaReportConsoleFallback,
} from "@/components/report/AreaReportConsole";

export default function ReportsPage() {
  return (
    <Suspense fallback={<AreaReportConsoleFallback />}>
      <AreaReportConsole />
    </Suspense>
  );
}