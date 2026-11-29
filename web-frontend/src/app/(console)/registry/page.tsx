import { Suspense } from "react";
import {
  RegistryConsole,
  RegistryConsoleFallback,
} from "@/components/RegistryConsole";

export default function RegistryPage() {
  return (
    <Suspense fallback={<RegistryConsoleFallback />}>
      <RegistryConsole />
    </Suspense>
  );
}
