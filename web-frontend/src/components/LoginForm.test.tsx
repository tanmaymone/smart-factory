// @vitest-environment jsdom
import { render, screen } from "@testing-library/react";
import { describe, expect, it, vi } from "vitest";
import { LoginForm } from "@/components/LoginForm";

vi.mock("next/navigation", () => ({
  useRouter: () => ({ replace: vi.fn() }),
  useSearchParams: () => new URLSearchParams(),
}));

vi.mock("@/components/AuthProvider", () => ({
  useAuth: () => ({ refresh: vi.fn(), state: { status: "anonymous" } }),
}));

describe("SF-M54 console login", () => {
  it("shows user id step before methods", () => {
    render(<LoginForm />);
    expect(screen.getByRole("textbox", { name: "User ID" })).toBeTruthy();
    expect(screen.getByRole("button", { name: /^Continue$/ })).toBeTruthy();
  });
});