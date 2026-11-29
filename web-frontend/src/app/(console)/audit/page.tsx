import { Suspense } from "react";
import { AuditConsole, AuditConsoleFallback } from "@/components/AuditConsole";

export default function AuditPage() {
  return (
    <Suspense fallback={<AuditConsoleFallback />}>
      <AuditConsole />
    </Suspense>
  );
}
