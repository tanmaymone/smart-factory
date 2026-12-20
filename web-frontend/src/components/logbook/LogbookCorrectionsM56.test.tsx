// @vitest-environment jsdom
import { cleanup, render, screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { LogbookCorrectionRequestModal } from "@/components/logbook/LogbookCorrectionRequestModal";

const fetchMock = vi.fn();

describe("SF-M56 correction modal", () => {
  beforeEach(() => {
    vi.stubGlobal("fetch", fetchMock);
    fetchMock.mockReset();
  });

  afterEach(() => {
    cleanup();
    vi.unstubAllGlobals();
  });

  it("posts correction request with trimmed reason", async () => {
    const user = userEvent.setup();
    const onSubmitted = vi.fn();
    fetchMock.mockResolvedValueOnce({ ok: true, json: async () => ({ id: "req-1" }) });

    render(
      <LogbookCorrectionRequestModal
        open
        onOpenChange={() => {}}
        reading={{
          readingId: "r-1",
          equipmentBusinessId: "EQ-1",
          parameterName: "Pressure",
          valueText: "5",
          unit: "bar",
        }}
        onSubmitted={onSubmitted}
      />,
    );

    await user.type(screen.getByRole("textbox", { name: "Reason" }), "  parallax  ");
    await user.type(screen.getByRole("textbox", { name: "Proposed value" }), "5.5");
    await user.click(screen.getByRole("button", { name: /^Submit request$/ }));

    await waitFor(() => expect(fetchMock).toHaveBeenCalled());
    const [, init] = fetchMock.mock.calls[0]!;
    expect(init?.method).toBe("POST");
    expect(init?.body).toContain("parallax");
    expect(onSubmitted).toHaveBeenCalled();
  });

  it("surfaces 409 inline", async () => {
    const user = userEvent.setup();
    fetchMock.mockResolvedValueOnce({
      ok: false,
      status: 409,
      json: async () => ({ code: "CORRECTION_ALREADY_PENDING", message: "duplicate", fieldErrors: [] }),
    });

    render(
      <LogbookCorrectionRequestModal
        open
        onOpenChange={() => {}}
        reading={{
          readingId: "r-1",
          equipmentBusinessId: "EQ-1",
          parameterName: "Pressure",
          valueText: "5",
          unit: null,
        }}
      />,
    );

    await user.type(screen.getByRole("textbox", { name: "Reason" }), "again");
    await user.type(screen.getByRole("textbox", { name: "Proposed value" }), "6");
    await user.click(screen.getByRole("button", { name: /^Submit request$/ }));
    expect(await screen.findByText(/duplicate/i)).toBeInTheDocument();
  });
});