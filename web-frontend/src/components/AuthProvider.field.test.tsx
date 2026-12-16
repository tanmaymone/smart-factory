// @vitest-environment jsdom
import { cleanup, render, screen, waitFor } from "@testing-library/react";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";

const routerReplace = vi.fn();
let pathname = "/round/sign-in";

vi.mock("next/navigation", () => ({
  useRouter: () => ({ replace: routerReplace, push: vi.fn() }),
  usePathname: () => pathname,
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
    pathname = "/round/sign-in";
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

  it("keeps the console route mounted while the session check is in flight", async () => {
    pathname = "/hmi";
    const { fetchCurrentUser } = await import("@/lib/authApi");
    let resolveUser: (value: {
      ok: true;
      user: { displayName: string; role: "OPERATOR"; actorId: string };
    }) => void = () => {};
    vi.mocked(fetchCurrentUser).mockReturnValueOnce(
      new Promise((resolve) => {
        resolveUser = resolve;
      }),
    );

    const { AuthProvider } = await import("@/components/AuthProvider");
    render(
      <AuthProvider>
        <div data-testid="console-route">hmi</div>
      </AuthProvider>,
    );

    expect(screen.getByTestId("console-route")).toBeInTheDocument();
    expect(screen.getByText("Checking session…")).toBeInTheDocument();

    resolveUser({
      ok: true,
      user: { displayName: "Op", role: "OPERATOR", actorId: "op@x" },
    });
    await waitFor(() => expect(screen.queryByText("Checking session…")).not.toBeInTheDocument());
    expect(screen.getByTestId("console-route")).toBeInTheDocument();
  });
});