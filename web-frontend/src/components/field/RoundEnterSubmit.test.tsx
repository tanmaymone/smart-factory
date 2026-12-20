// @vitest-environment jsdom
import { cleanup, render, screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { RoundEnterTab } from "@/components/field/RoundEnterTab";
import { RoundHistoryTab } from "@/components/field/RoundHistoryTab";
import type { EquipmentByQrResponse } from "@/lib/logbookTypes";

vi.mock("@/lib/compressEvidenceImage", () => ({
  compressEvidenceImage: async (file: File) => file,
}));

vi.mock("@/lib/logbookApi", async (importOriginal) => {
  const actual = await importOriginal<typeof import("@/lib/logbookApi")>();
  return {
    ...actual,
    fetchReadingHistory: vi.fn().mockResolvedValue({
      items: [
        {
          id: "r-1",
          parameterName: "Steam pressure",
          valueText: "12",
          unit: "bar",
          recordedAt: new Date().toISOString(),
          recordedBy: "op@factory.com",
          hasEvidence: true,
          evidenceUrl: "/api/logbook/readings/r-1/evidence",
          evidenceReview: { verdict: "NOT_OK", issues: "Dial not visible" },
          correctionRequestStatus: null,
          unregistered: false,
          equipmentBusinessId: "EQ-1",
        },
      ],
      page: 0,
      size: 50,
      total: 1,
      totalPages: 1,
    }),
  };
});

vi.mock("@/components/AuthProvider", () => ({
  useAuth: () => ({
    state: { status: "authenticated", user: { role: "OPERATOR", actorId: "op@factory.com" } },
  }),
}));

const equipment: EquipmentByQrResponse = {
  id: "eq-1",
  siteId: "INDORE",
  lineId: "LINE-01",
  siteName: "Indore",
  lineName: "Line 01",
  areaName: null,
  businessId: "EQ-1",
  qrToken: "tok-abc",
  qrUrl: "https://sf.local/round/scan/tok-abc",
  active: true,
  parameters: [
    {
      id: "p-steam",
      equipmentId: "eq-1",
      name: "Steam pressure",
      unit: "bar",
      minValue: 0,
      maxValue: 20,
      active: true,
      linkedTagId: null,
      linkedTagCode: null,
      discrepancyDelta: null,
      liveTelemetry: null,
    },
    {
      id: "p-temp",
      equipmentId: "eq-1",
      name: "Inlet temp",
      unit: "C",
      minValue: 10,
      maxValue: 40,
      active: true,
      linkedTagId: null,
      linkedTagCode: null,
      discrepancyDelta: null,
      liveTelemetry: null,
    },
  ],
};

describe("SF-M54-05 Round enter submit", () => {
  const fetchMock = vi.fn();

  beforeEach(() => {
    document.cookie = "XSRF-TOKEN=test-csrf-token; path=/";
    fetchMock.mockReset();
    vi.stubGlobal("fetch", fetchMock);
    Object.defineProperty(globalThis.URL, "createObjectURL", {
      configurable: true,
      writable: true,
      value: vi.fn(() => "blob:mock-preview"),
    });
    Object.defineProperty(globalThis.URL, "revokeObjectURL", {
      configurable: true,
      writable: true,
      value: vi.fn(),
    });
  });

  afterEach(() => {
    cleanup();
    vi.unstubAllGlobals();
  });

  async function uploadFirstEvidence(user: ReturnType<typeof userEvent.setup>) {
    const file = new File(["bytes"], "evidence.jpg", { type: "image/jpeg" });
    const fileInput = document.querySelector('input[type="file"]') as HTMLInputElement;
    await user.upload(fileInput, file);
    await waitFor(() =>
      expect(screen.getByRole("button", { name: /^Submit readings$/ })).toBeEnabled(),
    );
  }

  it("blocks submit until each non-blank row has photo evidence", async () => {
    const user = userEvent.setup();
    render(<RoundEnterTab equipment={equipment} qrToken="tok-abc" />);
    const submit = screen.getByRole("button", { name: /^Submit readings$/ });
    expect(submit).toBeDisabled();
    await user.type(screen.getByLabelText(/Steam pressure/i), "15");
    expect(submit).toBeDisabled();
    await uploadFirstEvidence(user);
  });

  it("submits multipart with evidence:{ref} parts and omits blank rows", async () => {
    fetchMock.mockResolvedValueOnce(
      new Response(JSON.stringify({ insertedCount: 1 }), { status: 201 }),
    );
    render(<RoundEnterTab equipment={equipment} qrToken="tok-abc" />);
    const user = userEvent.setup();
    await user.type(screen.getByLabelText(/Steam pressure/i), "25");
    await uploadFirstEvidence(user);
    expect(screen.getByText(/outside configured range/i)).toBeInTheDocument();
    await user.click(screen.getByRole("button", { name: /^Submit readings$/ }));

    expect(fetchMock).toHaveBeenCalledTimes(1);
    const [, init] = fetchMock.mock.calls[0] as [string, RequestInit];
    expect(init.body).toBeInstanceOf(FormData);
    const form = init.body as FormData;
    const payload = JSON.parse(form.get("payload") as string);
    expect(payload.entries).toHaveLength(1);
    const evidenceKeys = [...form.keys()].filter((k) => k.startsWith("evidence:"));
    expect(evidenceKeys).toHaveLength(1);
    expect(evidenceKeys[0]).toMatch(/^evidence:[a-f0-9]+$/);
    expect(form.get(evidenceKeys[0]!)).toBeInstanceOf(File);
    const headers = init.headers as Record<string, string> | Headers;
    const contentType =
      headers instanceof Headers ? headers.get("Content-Type") : headers["Content-Type"];
    expect(contentType).toBeFalsy();
  });

  it("SF-M59-04 merges catalog and ad-hoc entries when each has evidence", async () => {
    fetchMock.mockResolvedValueOnce(
      new Response(JSON.stringify({ insertedCount: 2 }), { status: 201 }),
    );
    render(<RoundEnterTab equipment={equipment} qrToken="tok-abc" />);
    const user = userEvent.setup();
    await user.type(screen.getByLabelText(/Steam pressure/i), "12");
    await uploadFirstEvidence(user);
    await user.click(screen.getByRole("button", { name: /Add parameter/i }));
    await user.type(screen.getByLabelText(/^Name$/i), "Bearing Temp");
    await user.type(screen.getByLabelText(/^Value$/i), "42");
    const file = new File(["x"], "b.jpg", { type: "image/jpeg" });
    const fileInputs = document.querySelectorAll('input[type="file"]');
    await user.upload(fileInputs[fileInputs.length - 1] as HTMLInputElement, file);
    await waitFor(() =>
      expect(screen.getByRole("button", { name: /^Submit readings$/ })).toBeEnabled(),
    );
    await user.click(screen.getByRole("button", { name: /^Submit readings$/ }));
    const form = (fetchMock.mock.calls[0] as [string, RequestInit])[1].body as FormData;
    const payload = JSON.parse(form.get("payload") as string);
    expect(payload.entries).toHaveLength(2);
    expect(payload.entries[0].parameterId).toBe("p-steam");
    expect(payload.entries[1].adhocName).toBe("Bearing Temp");
  });

  it("preserves input and shows step-up CTA on ROUND_STEP_UP_EXPIRED", async () => {
    const user = userEvent.setup();
    fetchMock.mockResolvedValueOnce(
      new Response(
        JSON.stringify({
          code: "ROUND_STEP_UP_EXPIRED",
          message: "expired",
          fieldErrors: [],
        }),
        { status: 403 },
      ),
    );
    render(<RoundEnterTab equipment={equipment} qrToken="tok-abc" />);
    const steam = screen.getByLabelText(/Steam pressure/i);
    await user.type(steam, "18");
    await uploadFirstEvidence(user);
    await user.click(screen.getByRole("button", { name: /^Submit readings$/ }));
    expect(steam).toHaveValue("18");
    const link = screen.getByRole("link", { name: /Verify biometrics to continue/i });
    expect(link).toHaveAttribute(
      "href",
      "/round/sign-in?reason=stepup&next=%2Fround%2Fscan%2Ftok-abc",
    );
  });

  it("renders History NOT_OK without blocking Enter interactions", async () => {
    render(
      <>
        <RoundHistoryTab qrToken="tok-abc" />
        <RoundEnterTab equipment={equipment} qrToken="tok-abc" />
      </>,
    );
    expect(await screen.findByText(/Photo check:/i)).toHaveTextContent("Dial not visible");
    const steam = screen.getByLabelText(/Steam pressure/i);
    await userEvent.setup().type(steam, "3");
    expect(steam).toHaveValue("3");
  });
});