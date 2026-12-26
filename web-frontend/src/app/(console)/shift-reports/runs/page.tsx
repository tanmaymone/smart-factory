import { Suspense } from "react";
import { ShiftReportFrame, ShiftReportFrameFallback } from "@/components/shiftreport/ShiftReportFrame";
import { ShiftRunHistory } from "@/components/shiftreport/ShiftRunHistory";

export default function ShiftReportRunsPage() {
  return (
    <Suspense fallback={<ShiftReportFrameFallback />}>
      <ShiftReportFrame>
        <ShiftRunHistory />
      </ShiftReportFrame>
    </Suspense>
  );
}