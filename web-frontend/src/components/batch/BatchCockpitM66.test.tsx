// @vitest-environment jsdom
import { cleanup, render, screen, waitFor } from "@testing-library/react";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { TelemetryStreamProvider } from "@/components/TelemetryStreamProvider";
import { BatchesConsole } from "@/components/batch/BatchesConsole";
import { mergeSignalUpdates } from "@/lib/batchLiveSignalMerge";
import type { TagLiveSignalDto } from "@/lib/recipeTypes";
import {
  setTelemetryStreamScope,
  subscribeTelemetryStream,
} from "@/lib/telemetryStreamHub";

const fetchMock = vi.fn();

vi.mock("@/lib/streamSession", () => ({
  connectTelemetryStream: vi.fn(() => ({ abort: vi.fn() })),
}));

const { connectTelemetryStream } = await import("@/lib/streamSession");

vi.mock("@/components/AuthProvider", () => ({
  useAuth: () => ({
    state: {
      status: "authenticated",
      user: { role: "OPERATOR", displayName: "Op", actorId: "op@x" },
    },
    refresh: vi.fn(),
    signOut: vi.fn(),
  }),
}));

vi.mock("next/navigation", () => ({
  useSearchParams: () => new URLSearchParams("siteId=INDORE&lineId=LINE-01&batchId=b1"),
  useRouter: () => ({ replace: vi.fn() }),
  usePathname: () => "/batches",
}));

const activeSites = [
  {
    id: "INDORE",
    name: "Indore",
    lifecycle: "ACTIVE",
    lines: [{ id: "LINE-01", name: "Line 01", lifecycle: "ACTIVE" }],
  },
];

vi.mock("@/hooks/useRegistryCatalogSelection", () => ({
  useRegistryCatalogSelection: () => ({
    selection: { siteId: "INDORE", lineId: "LINE-01" },
    catalog: [],
    catalogLoading: false,
    catalogError: null,
    hasValidLineSelection: true,
    replaceSelection: vi.fn(),
    refreshCatalog: vi.fn(),
    sites: activeSites,
  }),
}));

const baseSignal: TagLiveSignalDto = {
  tagCode: "TC1",
  unit: "C",
  mode: "LIVE",
  status: "WARMING_UP",
  filteredValue: 40,
  d1Value: 0.1,
  d2Value: 0.01,
  r2: 0.95,
  sampleCount: 3,
  minSamplesRequired: 5,
  windowSec: 60,
  valid: false,
  lastSampleAt: "2026-01-01T00:00:00Z",
  resetReason: null,
  lastReplayAt: null,
  replayCount: 1,
};

describe("SF-M66-02 batch cockpit", () => {
  beforeEach(() => {
    vi.stubGlobal("fetch", fetchMock);
    fetchMock.mockReset();
    fetchMock.mockImplementation(async (url: string) => {
      if (url.includes("/api/batches?")) {
        return {
          ok: true,
          json: async () => ({
            items: [
              {
                id: "b1",
                siteId: "INDORE",
                lineId: "LINE-01",
                recipeVersionId: "rv1",
                recipeCode: "RCP",
                recipeVersionNumber: 1,
                batchCode: "B-001",
                status: "RUNNING",
                currentPhaseId: "p1",
                currentPhase: { id: "p1", sequenceOrder: 1, phaseCode: "HEAT", name: "Heat" },
                autoCommandEnabled: false,
                batchContext: null,
                createdBy: "op",
                createdAt: "2026-01-01",
                startedBy: "op",
                startedAt: "2026-01-01",
                endedAt: null,
                outcomeGrade: null,
                notes: null,
              },
            ],
            page: 0,
            size: 50,
            totalElements: 1,
            totalPages: 1,
          }),
        };
      }
      if (url.includes("/api/recipes?")) return { ok: true, json: async () => [] };
      if (url.match(/\/api\/batches\/b1$/)) {
        return {
          ok: true,
          json: async () => ({
            id: "b1",
            siteId: "INDORE",
            lineId: "LINE-01",
            recipeVersionId: "rv1",
            recipeCode: "RCP",
            recipeVersionNumber: 1,
            batchCode: "B-001",
            status: "RUNNING",
            currentPhaseId: "p1",
            currentPhase: { id: "p1", sequenceOrder: 1, phaseCode: "HEAT", name: "Heat" },
            autoCommandEnabled: false,
            batchContext: null,
            createdBy: "op",
            createdAt: "2026-01-01",
            startedBy: "op",
            startedAt: "2026-01-01",
            endedAt: null,
            outcomeGrade: null,
            notes: null,
          }),
        };
      }
      if (url.includes("/api/batches/b1/signals/live")) {
        return {
          ok: true,
          json: async () => ({
            batchRunId: "b1",
            siteId: "INDORE",
            lineId: "LINE-01",
            recipeVersionId: "rv1",
            batchCode: "B-001",
            batchStatus: "RUNNING",
            currentPhaseId: "p1",
            liveTrackingActive: true,
            edgeHealthStatus: "ONLINE",
            windowSec: 60,
            evaluatedAt: "2026-01-01",
            signals: [baseSignal],
          }),
        };
      }
      if (url.includes("/api/recipes/versions/")) {
        return {
          ok: true,
          json: async () => ({
            id: "rv1",
            phases: [{ id: "p1", sequenceOrder: 1, phaseCode: "HEAT", name: "Heat", recipeVersionId: "rv1", phaseObjective: null, entryCriteria: null, exitCriteria: null, targetDurationSec: null, maxDurationSec: null, targetSetpoints: [], allowedManipulatedTags: [] }],
          }),
        };
      }
      if (url.includes("/api/recipes/automation-policy")) {
        return {
          ok: true,
          json: async () => ({
            siteId: "INDORE",
            lineId: "LINE-01",
            globalAutoCommandEnabled: false,
            lineAutoCommandEnabled: false,
            updatedBy: "x",
            updatedAt: null,
          }),
        };
      }
      if (url.includes("/api/batches/b1/automation-readiness")) {
        return {
          ok: true,
          json: async () => ({
            batchRunId: "b1",
            globalAutoCommandEnabled: false,
            lineAutoCommandEnabled: false,
            batchAutoCommandEnabled: false,
            autoCommandArmedAt: null,
            autoCommandArmEpoch: 0,
            circuitOpen: false,
            consecutiveAutoFailures: 0,
            circuitBreakerThreshold: 3,
            recipeVersionStatus: "APPROVED",
            recipeOwnerActorId: "admin",
            approvedBy: "admin2",
            edgeHealth: "ONLINE",
            ready: false,
            blockers: [],
          }),
        };
      }
      if (url.includes("/api/batches/b1/automation")) {
        return {
          ok: true,
          json: async () => ({
            batchRunId: "b1",
            siteId: "INDORE",
            lineId: "LINE-01",
            globalAutoCommandEnabled: false,
            lineAutoCommandEnabled: false,
            batchAutoCommandEnabled: false,
            circuitOpen: false,
            consecutiveAutoFailures: 0,
            circuitBreakerThreshold: 3,
            effectiveAutoCommandArmed: false,
          }),
        };
      }
      if (url.includes("/api/batches/b1/proposals")) return { ok: true, json: async () => [] };
      if (url.includes("/api/batch-ai/batches/b1/drift")) {
        return { ok: false, status: 404, json: async () => ({ code: "NO_ACTIVE_GOLDEN_PROFILE", message: "none", fieldErrors: [] }) };
      }
      if (url.includes("/api/batches/b1/rule-executions")) {
        return { ok: true, json: async () => ({ items: [], page: 0, size: 50, totalElements: 0, totalPages: 0 }) };
      }
      if (url.includes("/api/telemetry/latest") || url.includes("/api/telemetry/alarms") || url.includes("/api/registry/tags")) {
        return { ok: true, json: async () => [] };
      }
      return { ok: true, json: async () => [] };
    });
    setTelemetryStreamScope("", "", false);
    vi.mocked(connectTelemetryStream).mockClear();
  });

  afterEach(() => {
    setTelemetryStreamScope("", "", false);
    cleanup();
  });

  it("SF-M66-02 mounts single SSE session on ACTIVE scope", async () => {
    render(
      <TelemetryStreamProvider>
        <BatchesConsole />
      </TelemetryStreamProvider>,
    );
    await waitFor(() => expect(connectTelemetryStream).toHaveBeenCalledTimes(1));
    expect(await screen.findByTestId("batch-cockpit-live")).toBeTruthy();
  });

  it("SF-M66-02 merges SIGNAL_UPDATE without wiping minSamplesRequired", () => {
    const merged = mergeSignalUpdates(
      [baseSignal],
      [
        {
          tagCode: "TC1",
          status: "VALID",
          filteredValue: 41,
          d1Value: 0.2,
          d2Value: 0.02,
          r2: 0.99,
          sampleCount: 8,
          windowSec: 60,
          valid: true,
          resetReason: null,
        },
      ],
      "2026-01-01T00:01:00Z",
    );
    expect(merged[0].minSamplesRequired).toBe(5);
    expect(merged[0].unit).toBe("C");
    expect(merged[0].status).toBe("VALID");
  });

  it("SF-M66-02 fans out BATCH_EVENT to multiple subscribers", () => {
    setTelemetryStreamScope("INDORE", "LINE-01", true);
    const a = vi.fn();
    const b = vi.fn();
    const releaseA = subscribeTelemetryStream({ onBatchEvent: a });
    const releaseB = subscribeTelemetryStream({ onBatchEvent: b });
    const call = vi.mocked(connectTelemetryStream).mock.calls[0];
    const handlers = call?.[2];
    const event = {
      siteId: "INDORE",
      lineId: "LINE-01",
      batchRunId: "b1",
      capturedAt: "2026-01-01",
      eventType: "SIGNAL_UPDATE" as const,
      signals: [],
    };
    handlers?.onBatchEvent?.(event);
    expect(a).toHaveBeenCalledTimes(1);
    expect(b).toHaveBeenCalledTimes(1);
    releaseA();
    releaseB();
  });
});