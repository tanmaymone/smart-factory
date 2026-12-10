// @vitest-environment jsdom
import { cleanup, render, screen } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { RoundEnterTab } from "@/components/field/RoundEnterTab";
import type { EquipmentByQrResponse } from "@/lib/logbookTypes";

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

describe("SF-M54-03 Round enter submit", () => {
  const fetchMock = vi.fn();

  beforeEach(() => {
    document.cookie = "XSRF-TOKEN=test-csrf-token; path=/";
    fetchMock.mockReset();
    vi.stubGlobal("fetch", fetchMock);
  });

  afterEach(() => {
    cleanup();
    vi.unstubAllGlobals();
  });

  it("warns out of range but omits blank entries on JSON submit", async () => {
    const user = userEvent.setup();
    fetchMock.mockResolvedValueOnce(
      new Response(JSON.stringify({ insertedCount: 1 }), { status: 200 }),
    );
    render(<RoundEnterTab equipment={equipment} qrToken="tok-abc" />);
    const steam = screen.getByLabelText(/Steam pressure/i);
    await user.type(steam, "25");
    expect(screen.getByText(/outside configured range/i)).toBeInTheDocument();
    await user.click(screen.getByRole("button", { name: /Submit readings/i }));

    expect(fetchMock).toHaveBeenCalledTimes(1);
    const [url, init] = fetchMock.mock.calls[0] as [string, RequestInit];
    expect(url).toBe("/api/logbook/readings");
    expect(init.method).toBe("POST");
    const headers = init.headers as Record<string, string>;
    expect(headers["X-XSRF-TOKEN"]).toBe("test-csrf-token");
    expect(headers["Idempotency-Key"]).toBeTruthy();
    const body = JSON.parse(init.body as string);
    expect(body.entries).toHaveLength(1);
    expect(body.entries[0].parameterId).toBe("p-steam");
  });

  it("submits multipart with evidence", async () => {
    const user = userEvent.setup();
    fetchMock.mockResolvedValueOnce(
      new Response(JSON.stringify({ insertedCount: 1 }), { status: 200 }),
    );
    render(<RoundEnterTab equipment={equipment} qrToken="tok-abc" />);
    await user.type(screen.getByLabelText(/Steam pressure/i), "15");
    const file = new File(["bytes"], "evidence.jpg", { type: "image/jpeg" });
    const fileInput = document.querySelector('input[type="file"]') as HTMLInputElement;
    await user.upload(fileInput, file);
    await user.click(screen.getByRole("button", { name: /Submit readings/i }));

    const [, init] = fetchMock.mock.calls[0] as [string, RequestInit];
    expect(init.body).toBeInstanceOf(FormData);
    const form = init.body as FormData;
    expect(form.get("evidence")).toBeInstanceOf(File);
    const payload = JSON.parse(form.get("payload") as string);
    expect(payload.entries).toHaveLength(1);
    const headers = init.headers as Record<string, string>;
    expect(headers["X-XSRF-TOKEN"]).toBe("test-csrf-token");
    expect(headers["Content-Type"]).toBeUndefined();
  });

  it("SF-M59-04 merges catalog and ad-hoc entries on JSON submit", async () => {
    const user = userEvent.setup();
    fetchMock.mockResolvedValueOnce(
      new Response(JSON.stringify({ insertedCount: 2 }), { status: 201 }),
    );
    render(<RoundEnterTab equipment={equipment} qrToken="tok-abc" />);
    await user.type(screen.getByLabelText(/Steam pressure/i), "12");
    await user.click(screen.getByRole("button", { name: /Add parameter/i }));
    const nameInput = screen.getByLabelText(/^Name$/i);
    await user.type(nameInput, "Bearing Temp");
    await user.type(screen.getByLabelText(/^Value$/i), "42");
    await user.click(screen.getByRole("button", { name: /Submit readings/i }));
    const body = JSON.parse((fetchMock.mock.calls[0] as [string, RequestInit])[1].body as string);
    expect(body.entries).toHaveLength(2);
    expect(body.entries[0].parameterId).toBe("p-steam");
    expect(body.entries[1].adhocName).toBe("Bearing Temp");
    expect(body.entries[1].parameterId).toBeUndefined();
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
    await user.click(screen.getByRole("button", { name: /Submit readings/i }));
    expect(steam).toHaveValue("18");
    const link = screen.getByRole("link", { name: /Verify biometrics to continue/i });
    expect(link).toHaveAttribute(
      "href",
      "/round/sign-in?reason=stepup&next=%2Fround%2Fscan%2Ftok-abc",
    );
  });
});