import type { ConnectionStatus } from "@/lib/types";
import {
  connectTelemetryStream,
  type StreamHandlers,
  type StreamSession,
} from "@/lib/streamSession";

type HubSubscriber = {
  handlers: Partial<StreamHandlers>;
};

let session: StreamSession | null = null;
let scope: { siteId: string; lineId: string } | null = null;
let scopeEnabled = false;
let status: ConnectionStatus = "disconnected";
const subscribers = new Set<HubSubscriber>();

function notifyStatus(next: ConnectionStatus) {
  status = next;
  for (const subscriber of subscribers) {
    subscriber.handlers.onStatus?.(next);
  }
}

function fanOut<K extends keyof StreamHandlers>(
  key: K,
  value: Parameters<NonNullable<StreamHandlers[K]>>[0],
) {
  for (const subscriber of subscribers) {
    const handler = subscriber.handlers[key];
    if (typeof handler === "function") {
      (handler as (arg: typeof value) => void)(value);
    }
  }
}

function mergedHandlers(): StreamHandlers {
  return {
    onStatus: notifyStatus,
    onTag: (data) => fanOut("onTag", data),
    onAlarm: (data) => fanOut("onAlarm", data),
    onCommand: (event) => fanOut("onCommand", event),
    onCriticalWrite: (event) => fanOut("onCriticalWrite", event),
    onRecipeEvent: (event) => fanOut("onRecipeEvent", event),
    onEdgeStatus: (state) => fanOut("onEdgeStatus", state),
    onUnauthorized: () => {
      for (const subscriber of subscribers) {
        subscriber.handlers.onUnauthorized?.();
      }
    },
  };
}

function stopSession() {
  session?.abort();
  session = null;
}

function startSession(siteId: string, lineId: string) {
  stopSession();
  scope = { siteId, lineId };
  notifyStatus("connecting");
  session = connectTelemetryStream(siteId, lineId, mergedHandlers());
}

export function setTelemetryStreamScope(
  siteId: string,
  lineId: string,
  enabled: boolean,
) {
  scopeEnabled = enabled;
  if (!enabled) {
    stopSession();
    scope = null;
    notifyStatus("disconnected");
    return;
  }
  if (
    scope?.siteId === siteId &&
    scope?.lineId === lineId &&
    session != null
  ) {
    return;
  }
  startSession(siteId, lineId);
}

export function subscribeTelemetryStream(
  handlers: Partial<StreamHandlers>,
): () => void {
  const subscriber: HubSubscriber = { handlers };
  subscribers.add(subscriber);
  handlers.onStatus?.(status);
  return () => {
    subscribers.delete(subscriber);
  };
}

export function getTelemetryStreamStatus(): ConnectionStatus {
  return scopeEnabled ? status : "disconnected";
}