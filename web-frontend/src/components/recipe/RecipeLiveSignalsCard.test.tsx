// @vitest-environment jsdom
import { describe, expect, it } from "vitest";
import { render, screen } from "@testing-library/react";
import { RecipeLiveSignalsCard } from "@/components/recipe/RecipeLiveSignalsCard";

describe("RecipeLiveSignalsCard", () => {
  it("filters signals to tags referenced by the rule", () => {
    render(
      <RecipeLiveSignalsCard
        condition={{
          type: "PREDICATE",
          metric: "VALUE",
          tagCode: "T1",
          operator: "GT",
          threshold: 1,
          low: null,
          high: null,
          minR2: null,
        }}
        action={{ targetTagCode: "T1", targetValue: 0, maxDeltaPerCommand: null }}
        signals={[
          {
            tagCode: "T1",
            unit: "C",
            status: "VALID",
            value: 2,
            d1: null,
            d2: null,
            r2: null,
            sampleCount: 1,
            windowSec: 60,
            valid: true,
            lastSampleAt: null,
            resetReason: null,
          },
          {
            tagCode: "OTHER",
            unit: null,
            status: "VALID",
            value: 9,
            d1: null,
            d2: null,
            r2: null,
            sampleCount: 1,
            windowSec: 60,
            valid: true,
            lastSampleAt: null,
            resetReason: null,
          },
        ]}
      />,
    );
    expect(screen.getByText("T1")).toBeInTheDocument();
    expect(screen.queryByText("OTHER")).not.toBeInTheDocument();
  });

  it("shows threshold context for predicates", () => {
    render(
      <RecipeLiveSignalsCard
        condition={{
          type: "PREDICATE",
          metric: "VALUE",
          tagCode: "T1",
          operator: "GT",
          threshold: 1.5,
          low: null,
          high: null,
          minR2: null,
        }}
        action={null}
        signals={[
          {
            tagCode: "T1",
            unit: null,
            status: "VALID",
            value: 2,
            d1: null,
            d2: null,
            r2: null,
            sampleCount: 1,
            windowSec: 60,
            valid: true,
            lastSampleAt: null,
            resetReason: null,
          },
        ]}
      />,
    );
    expect(screen.getByText(/1\.5/)).toBeInTheDocument();
    expect(screen.getAllByText(/now/i).length).toBeGreaterThan(0);
  });
});