import { Suspense } from "react";
import { ShiftReportFrame, ShiftReportFrameFallback } from "@/components/shiftreport/ShiftReportFrame";
import { ShiftSchedulesConsole } from "@/components/shiftreport/ShiftSchedulesConsole";

export default function ShiftReportsPage() {
  return (
    <Suspense fallback={<ShiftReportFrameFallback />}>
      <ShiftReportFrame>
        <ShiftSchedulesConsole />
      </ShiftReportFrame>
    </Suspense>
  );
}