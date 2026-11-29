"use client";

import {
  createContext,
  useContext,
  useEffect,
  useState,
  type ReactNode,
} from "react";
import { useSearchParams } from "next/navigation";
import { useAuth } from "@/components/AuthProvider";
import {
  setTelemetryStreamScope,
  subscribeTelemetryStream,
} from "@/lib/telemetryStreamHub";
import type { ConnectionStatus } from "@/lib/types";

const TelemetryStreamContext = createContext<ConnectionStatus>("disconnected");

export function useConsoleStreamStatus(): ConnectionStatus {
  return useContext(TelemetryStreamContext);
}

export function TelemetryStreamProvider({ children }: { children: ReactNode }) {
  const searchParams = useSearchParams();
  const siteId = searchParams.get("siteId")?.trim() ?? "";
  const lineId = searchParams.get("lineId")?.trim() ?? "";
  const enabled = siteId.length > 0 && lineId.length > 0;
  const { refresh } = useAuth();
  const [status, setStatus] = useState<ConnectionStatus>("disconnected");

  useEffect(() => {
    setTelemetryStreamScope(siteId, lineId, enabled);
  }, [siteId, lineId, enabled]);

  useEffect(() => {
    return subscribeTelemetryStream({
      onStatus: setStatus,
      onUnauthorized: () => {
        void refresh();
      },
    });
  }, [refresh]);

  const displayed = enabled ? status : "disconnected";

  return (
    <TelemetryStreamContext.Provider value={displayed}>
      {children}
    </TelemetryStreamContext.Provider>
  );
}