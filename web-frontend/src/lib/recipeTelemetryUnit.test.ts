import { describe, expect, it } from "vitest";
import { formatTelemetryUnit } from "@/lib/recipeTelemetryUnit";

describe("formatTelemetryUnit", () => {
  it("normalizes Celcius typo to °C", () => {
    expect(formatTelemetryUnit("Celcius")).toBe("°C");
    expect(formatTelemetryUnit("celsius")).toBe("°C");
  });
});