import { Suspense } from "react";
import { LiveConsole, LiveConsoleFallback } from "@/components/LiveConsole";

export default function HomePage() {
  return (
    <Suspense fallback={<LiveConsoleFallback />}>
      <LiveConsole />
    </Suspense>
  );
}
