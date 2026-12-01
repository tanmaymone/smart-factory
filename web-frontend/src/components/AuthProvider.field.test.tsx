// @vitest-environment jsdom
import { cleanup, render, screen, waitFor } from "@testing-library/react";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";

const routerReplace = vi.fn();

vi.mock("next/navigation", () => ({
  useRouter: () => ({ replace: routerReplace, push: vi.fn() }),
  usePathname: () => "/round/sign-in",
  useSearchParams: () => new URLSearchParams(),
}));

vi.mock("@/lib/authApi", () => ({
  fetchCurrentUser: vi.fn().mockResolvedValue({
    ok: true,
    user: { displayName: "Op", role: "OPERATOR", actorId: "op@x" },
  }),
  logoutSession: vi.fn(),
  sanitizeNextPath: (p: string | null) => p ?? "/",
}));

describe("SF-M54-04 AuthProvider field sign-in", () => {
  beforeEach(() => {
    routerReplace.mockReset();
  });

  afterEach(() => {
    cleanup();
  });

  it("does not redirect authenticated users away from /round/sign-in", async () => {
    const { AuthProvider } = await import("@/components/AuthProvider");
    render(
      <AuthProvider>
        <div data-testid="child">stay</div>
      </AuthProvider>,
    );
    await waitFor(() => expect(screen.getByTestId("child")).toBeInTheDocument());
    expect(routerReplace).not.toHaveBeenCalled();
  });
});