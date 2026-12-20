import { describe, expect, it } from "vitest";
import { enrollmentUrlToQrSvg } from "@/lib/qrSvg";

describe("SF-UX enrollment QR SVG", () => {
  it("generates SVG markup for short sf.local URLs", () => {
    const url = "https://sf.local/round/sign-in?enroll=abc123";
    const result = enrollmentUrlToQrSvg(url, 200);
    expect(result.ok).toBe(true);
    if (!result.ok) return;
    expect(result.svgMarkup).toContain("<svg");
    expect(result.svgMarkup).toContain("rect");
  });

  it("handles long production-style enrollment URLs or returns TOO_LONG", () => {
    const longUrl = `https://sf.local/round/sign-in?enroll=${"x".repeat(160)}`;
    const result = enrollmentUrlToQrSvg(longUrl, 200);
    expect(result.ok === true || (result.ok === false && result.reason === "TOO_LONG")).toBe(true);
  });

  it("falls back gracefully for empty input", () => {
    expect(enrollmentUrlToQrSvg("").ok).toBe(false);
  });
});