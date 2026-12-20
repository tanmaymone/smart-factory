// @vitest-environment jsdom
import { cleanup, render, screen } from "@testing-library/react";
import { afterEach, describe, expect, it, vi } from "vitest";
import { LogbookApprovalQueueCard } from "@/components/logbook/LogbookApprovalQueueCard";
import type { CorrectionRequestItem } from "@/lib/logbookTypes";

function row(partial: Partial<CorrectionRequestItem>): CorrectionRequestItem {
  return {
    id: "cr-1",
    readingId: "r-1",
    siteId: "INDORE",
    lineId: "LINE-01",
    equipmentId: "eq-1",
    equipmentBusinessId: "EQ-1",
    parameterId: "p-1",
    parameterName: "Temp",
    unit: "C",
    unregistered: false,
    minValue: null,
    maxValue: null,
    status: "PENDING",
    action: "UPDATE",
    priorValueText: "10",
    priorValueNumeric: 10,
    proposedValueText: "11",
    proposedValueNumeric: 11,
    newValueText: null,
    newValueNumeric: null,
    reason: "Typo",
    recordedBy: "operator@x",
    recordedAt: "2026-01-01T00:00:00Z",
    hasEvidence: false,
    evidenceUrl: null,
    evidenceReview: null,
    requestedBy: "operator@x",
    requestedAt: "2026-01-01T00:00:00Z",
    reviewedBy: null,
    reviewedAt: null,
    reviewNote: null,
    correctionRecordId: null,
    ...partial,
  };
}

describe("SF-M56 approval queue card UX", () => {
  afterEach(() => cleanup());

  it("renders Before and After values", () => {
    render(<LogbookApprovalQueueCard row={row({})} currentActorId="admin@x" onReviewed={vi.fn()} />);
    expect(screen.getByText("Before")).toBeInTheDocument();
    expect(screen.getByText("After")).toBeInTheDocument();
    expect(screen.getByText("10")).toBeInTheDocument();
    expect(screen.getByText("11")).toBeInTheDocument();
  });

  it("shows audit retention callout for DELETE", () => {
    render(
      <LogbookApprovalQueueCard
        row={row({ action: "DELETE", proposedValueText: null })}
        currentActorId="admin@x"
        onReviewed={vi.fn()}
      />,
    );
    expect(screen.getByText(/MinIO photo in audit/i)).toBeInTheDocument();
  });

  it("disables approve/reject for self-requested corrections", () => {
    render(
      <LogbookApprovalQueueCard row={row({ requestedBy: "admin@x" })} currentActorId="admin@x" onReviewed={vi.fn()} />,
    );
    expect(screen.getByRole("button", { name: "Approve" })).toBeDisabled();
    expect(screen.getByRole("button", { name: "Reject" })).toBeDisabled();
    expect(screen.getByText(/another admin must review/i)).toBeInTheDocument();
  });
});