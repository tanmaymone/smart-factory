// @vitest-environment jsdom
import { cleanup, render, screen } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { afterEach, describe, expect, it, vi } from "vitest";
import { BatchAiAssistantDrawer } from "@/components/batch/BatchAiAssistantDrawer";
import { resolveWriteHandoffRow } from "@/lib/writeHandoff";
import type { TagMapping } from "@/lib/types";

const fetchMock = vi.fn();

vi.mock("@/lib/telemetryStreamHub", () => ({
  subscribeTelemetryStream: () => () => {},
}));

vi.mock("@/components/AuthProvider", () => ({
  useAuth: () => ({
    state: { status: "authenticated", user: { role: "OPERATOR", actorId: "op" } },
    refresh: vi.fn(),
  }),
}));

describe("SF-M66-03 proposals and AI drawer", () => {
  afterEach(() => cleanup());

  const tag: TagMapping = {
    id: "tag-1",
    siteId: "INDORE",
    lineId: "LINE-01",
    tagCode: "MV1",
    description: "",
    protocol: "OPC_UA",
    endpointUrl: "opc.tcp://localhost",
    externalAddress: "ns=1;s=1",
    writable: true,
    lifecycle: "ACTIVE",
    dataType: "FLOAT",
    minValue: 0,
    maxValue: 100,
    deadband: 0.1,
    unit: "%",
    warningLow: null,
    warningHigh: null,
    criticalLow: null,
    criticalHigh: null,
    interlockRuleKey: null,
    critical: false,
  };

  it("SF-M66-03 blocks handoff when scope not ACTIVE", () => {
    const { blockReason } = resolveWriteHandoffRow({
      tagCode: "MV1",
      registry: [tag],
      liveSamples: {},
      siteLifecycle: "DRAFT",
      lineLifecycle: "ACTIVE",
    });
    expect(blockReason).toBe("SCOPE_NOT_ACTIVE");
  });

  it("SF-M66-03 shows modelId without provider select", async () => {
    vi.stubGlobal("fetch", fetchMock);
    fetchMock.mockResolvedValue({
      ok: true,
      json: async () => ({
        items: [
          {
            id: "s1",
            batchRunId: "b1",
            phaseId: "p1",
            siteId: "INDORE",
            lineId: "LINE-01",
            triggerType: "ON_DEMAND",
            modelId: "meta-llama/Llama-3",
            promptVersion: "v1",
            diagnosticOnly: false,
            summaryText: "Summary",
            confidenceScore: 0.8,
            evidenceCited: ["drift"],
            proposedActions: [
              {
                actionIndex: 0,
                tagCode: "MV1",
                proposedValue: 50,
                currentValue: 40,
                unit: "%",
                rationale: "raise",
                expectedEffect: null,
                guardrailStatus: "PASSED",
                guardrailFailureCodes: [],
                guardrailFailureDetails: [],
              },
            ],
            guardrailStatus: "PASSED",
            status: "PENDING",
            expiresAt: "2026-12-31",
            createdAt: "2026-01-01",
            commandId: null,
            reviewedBy: null,
            reviewedAt: null,
            dismissalReason: null,
            reviewNote: null,
          },
        ],
        page: 0,
        size: 20,
        totalElements: 1,
        totalPages: 1,
      }),
    });
    render(
      <BatchAiAssistantDrawer
        open
        onOpenChange={() => {}}
        siteId="INDORE"
        lineId="LINE-01"
        batchId="b1"
        generation={1}
        siteLifecycle="ACTIVE"
        lineLifecycle="ACTIVE"
        registry={[tag]}
        liveSamples={{}}
        edgeHealth={{ siteId: "INDORE", status: "ONLINE", stale: false } as never}
        phases={[]}
        currentPhaseId={null}
        lastCommandEvent={null}
        canOperate
        canWrite
      />,
    );
    expect((await screen.findByTestId("ai-model-id")).textContent).toContain("meta-llama/Llama-3");
    expect(screen.queryByRole("combobox", { name: /provider/i })).toBeNull();
  });

  it("SF-M66-03 renders CONTEXT_INCOMPLETE callout", async () => {
    const user = userEvent.setup();
    vi.stubGlobal("fetch", fetchMock);
    fetchMock.mockImplementation(async (url: string, init?: RequestInit) => {
      if (init?.method === "POST") {
        return {
          ok: false,
          status: 422,
          json: async () => ({
            code: "CONTEXT_INCOMPLETE",
            message: "missing",
            fieldErrors: [],
            details: {
              missingMetadata: [
                { category: "LINE_PROCESS_PROFILE", target: "INDORE/LINE-01", message: "missing profile" },
              ],
              diagnosticOnlySupported: true,
            },
          }),
        };
      }
      return { ok: true, json: async () => ({ items: [], page: 0, size: 20, totalElements: 0, totalPages: 0 }) };
    });
    render(
      <BatchAiAssistantDrawer
        open
        onOpenChange={() => {}}
        siteId="INDORE"
        lineId="LINE-01"
        batchId="b1"
        generation={1}
        siteLifecycle="ACTIVE"
        lineLifecycle="ACTIVE"
        registry={[tag]}
        liveSamples={{}}
        phases={[]}
        currentPhaseId={null}
        lastCommandEvent={null}
        canOperate
        canWrite
      />,
    );
    await user.click(await screen.findByRole("button", { name: /analyze batch/i }));
    expect(await screen.findByTestId("context-incomplete")).toBeTruthy();
  });

  it("SF-M68 prompt chip fills textarea without analyze", async () => {
    const user = userEvent.setup();
    fetchMock.mockClear();
    vi.stubGlobal("fetch", fetchMock);
    fetchMock.mockResolvedValue({
      ok: true,
      json: async () => ({ items: [], page: 0, size: 20, totalElements: 0, totalPages: 0 }),
    });
    render(
      <BatchAiAssistantDrawer
        open
        onOpenChange={() => {}}
        siteId="INDORE"
        lineId="LINE-01"
        batchId="b1"
        generation={1}
        siteLifecycle="ACTIVE"
        lineLifecycle="ACTIVE"
        registry={[tag]}
        liveSamples={{}}
        phases={[
          {
            id: "p1",
            recipeVersionId: "rv1",
            sequenceOrder: 1,
            phaseCode: "RUN",
            name: "Run",
            phaseObjective: null,
            entryCriteria: null,
            exitCriteria: null,
            targetDurationSec: null,
            maxDurationSec: null,
            targetSetpoints: [{ tagCode: "PV1", targetValue: 10, tolerance: null, unit: null }],
            allowedManipulatedTags: ["MV1"],
          },
        ]}
        currentPhaseId="p1"
        lastCommandEvent={null}
        canOperate
        canWrite
      />,
    );
    await user.click(screen.getByTestId("ai-prompt-chip-zero-reading"));
    const area = screen.getByLabelText(/operator prompt/i) as HTMLTextAreaElement;
    expect(area.value).toContain("PV1");
    const postAnalyze = fetchMock.mock.calls.filter(
      ([url, init]) =>
        String(url).includes("/suggestions") && init?.method === "POST",
    );
    expect(postAnalyze.length).toBe(0);
  });
});