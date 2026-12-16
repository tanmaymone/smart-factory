import { Suspense } from "react";
import { HmiStudio, HmiStudioFallback } from "@/components/hmi/HmiStudio";

export default function HmiStudioPage() {
  return (
    <Suspense fallback={<HmiStudioFallback />}>
      <HmiStudio />
    </Suspense>
  );
}