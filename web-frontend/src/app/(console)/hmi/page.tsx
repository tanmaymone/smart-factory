import { Suspense } from "react";
import { HmiRuntime, HmiRuntimeFallback } from "@/components/hmi/HmiRuntime";

export default function HmiPage() {
  return (
    <Suspense fallback={<HmiRuntimeFallback />}>
      <HmiRuntime />
    </Suspense>
  );
}