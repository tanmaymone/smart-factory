import { Suspense } from "react";
import {
  LogbookMonitorPlaceholder,
  LogbookMonitorPlaceholderFallback,
} from "@/components/logbook/LogbookMonitorPlaceholder";

export default function LogbookMonitorPage() {
  return (
    <Suspense fallback={<LogbookMonitorPlaceholderFallback />}>
      <LogbookMonitorPlaceholder />
    </Suspense>
  );
}