import { describe, expect, it } from "vitest";
import { formatRecipeTriggeredAt } from "@/lib/recipeInstantDisplay";

describe("recipeInstantDisplay", () => {
  it("formats site timezone label with seconds when same day", () => {
    const iso = "2026-01-15T10:30:47.000Z";
    const nowMs = Date.parse("2026-01-15T10:31:00.000Z");
    const out = formatRecipeTriggeredAt(iso, "UTC", nowMs);
    expect(out.label).toMatch(/47/);
    expect(out.utcTitle).toContain(iso);
    expect(out.relative).toBe("13s ago");
  });

  it("distinguishes same-minute executions via seconds", () => {
    const a = formatRecipeTriggeredAt("2026-01-15T10:30:10.000Z", "UTC", Date.parse("2026-01-15T12:00:00.000Z"));
    const b = formatRecipeTriggeredAt("2026-01-15T10:30:47.000Z", "UTC", Date.parse("2026-01-15T12:00:00.000Z"));
    expect(a.label).not.toBe(b.label);
  });

  it("falls back when timezone invalid", () => {
    const iso = "2026-01-15T10:30:00.000Z";
    const out = formatRecipeTriggeredAt(iso, "Not/AZone");
    expect(out.label).toBe(iso);
  });
});