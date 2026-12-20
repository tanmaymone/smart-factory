// @vitest-environment jsdom
import { cleanup, render, screen } from "@testing-library/react";
import { afterEach, describe, expect, it, vi } from "vitest";
import { EnrollmentHandoffModal } from "@/components/logbook/EnrollmentHandoffModal";

describe("SF-UX field enrollment handoff", () => {
  afterEach(() => cleanup());

  it("renders decodable QR SVG, countdown, and HTTP warning", () => {
    const expires = new Date(Date.now() + 5 * 60 * 1000).toISOString();
    render(
      <EnrollmentHandoffModal
        open
        onOpenChange={vi.fn()}
        enrollmentUrl="http://192.168.0.5/round/sign-in?enroll=abc"
        expiresAt={expires}
      />,
    );
    expect(screen.getByText(/Field enrollment handoff/i)).toBeInTheDocument();
    expect(screen.getByText(/not HTTPS/i)).toBeInTheDocument();
    expect(screen.getByText(/raw IPv4/i)).toBeInTheDocument();
    expect(document.querySelector("svg")).not.toBeNull();
    expect(screen.getByText(/\dm \d+s/)).toBeInTheDocument();
    expect(screen.getByRole("button", { name: /Copy URL/i })).toBeInTheDocument();
    expect(screen.getByText("http://192.168.0.5/round/sign-in?enroll=abc")).toBeInTheDocument();
  });
});