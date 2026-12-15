import { Suspense } from "react";
import {
  CriticalWriteApprovalsConsole,
  CriticalWriteApprovalsConsoleFallback,
} from "@/components/approvals/CriticalWriteApprovalsConsole";

export default function ApprovalsPage() {
  return (
    <Suspense fallback={<CriticalWriteApprovalsConsoleFallback />}>
      <CriticalWriteApprovalsConsole />
    </Suspense>
  );
}