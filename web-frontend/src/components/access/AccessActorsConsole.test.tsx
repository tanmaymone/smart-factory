// @vitest-environment jsdom
import { cleanup, render, screen, waitFor, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { AccessActorsConsole } from "@/components/access/AccessActorsConsole";
import { CONSOLE_NAV_GROUPS } from "@/lib/consoleNav";

const fetchMock = vi.fn();
let mockRole = "ONBOARDING_ADMIN";
let mockActorId = "admin@factory.com";

vi.mock("@/components/AuthProvider", () => ({
  useAuth: () => ({
    state: {
      status: "authenticated",
      user: { role: mockRole, displayName: "Admin", actorId: mockActorId },
    },
    refresh: vi.fn(),
    signOut: vi.fn(),
  }),
}));

vi.mock("next/navigation", () => ({
  useSearchParams: () => new URLSearchParams("siteId=HOWRAH&lineId=MX-01"),
  usePathname: () => "/access",
  useRouter: () => ({ replace: vi.fn(), push: vi.fn() }),
}));

vi.mock("@/hooks/useRegistryCatalogSelection", () => ({
  useRegistryCatalogSelection: () => ({
    catalog: { sites: [{ id: "HOWRAH", lines: [{ id: "MX-01" }] }] },
    catalogLoading: false,
    selection: { siteId: "HOWRAH", lineId: "MX-01", site: { id: "HOWRAH" } },
    replaceSelection: vi.fn(),
  }),
}));

vi.mock("@/components/ConsoleHeader", () => ({
  ConsoleHeader: () => <div data-testid="console-header" />,
  ConsoleHeaderFallback: () => null,
}));

describe("SF-M42 AccessActorsConsole", () => {
  beforeEach(() => {
    fetchMock.mockReset();
    global.fetch = fetchMock;
    mockRole = "ONBOARDING_ADMIN";
    mockActorId = "admin@factory.com";
  });

  afterEach(() => {
    cleanup();
  });

  function listResponse(actors: unknown[]) {
    return {
      ok: true,
      status: 200,
      json: async () => actors,
    };
  }

  it("TC-1 lists actors, validates password, creates and edits with optional rotate", async () => {
    const user = userEvent.setup();
    fetchMock.mockImplementation(async (input: RequestInfo, init?: RequestInit) => {
      const url = typeof input === "string" ? input : input.url;
      if (url === "/api/access/actors" && (!init || init.method === undefined)) {
        return listResponse([
          {
            actorId: "op@plant",
            displayName: "Plant Operator",
            role: "OPERATOR",
            enabled: true,
          },
        ]);
      }
      if (url === "/api/access/actors" && init?.method === "POST") {
        const body = JSON.parse(String(init.body)) as Record<string, unknown>;
        if (body.actorId === "new@plant" && body.displayName === "New Op") {
          return {
            ok: true,
            status: 201,
            json: async () => ({
              actorId: "new@plant",
              displayName: "New Op",
              role: "OPERATOR",
              enabled: true,
            }),
          };
        }
        if (body.actorId === "op@plant") {
          return {
            ok: true,
            status: 200,
            json: async () => ({
              actorId: "op@plant",
              displayName: "Updated Op",
              role: "OPERATOR",
              enabled: true,
            }),
          };
        }
      }
      throw new Error(`unexpected fetch ${url}`);
    });

    render(<AccessActorsConsole />);
    await waitFor(() => expect(screen.getByText("op@plant")).toBeInTheDocument());

    await user.click(screen.getAllByRole("button", { name: "Create actor" })[0]);
    await user.type(screen.getByLabelText("Actor id", { selector: "input" }), "new@plant");
    await user.type(screen.getByLabelText("Display name", { selector: "input" }), "New Op");
    await user.type(screen.getByLabelText("Password", { selector: "input" }), "short");
    const submitCreate = () =>
      user.click(screen.getAllByRole("button", { name: "Create actor" }).at(-1)!);
    await submitCreate();
    expect(screen.getByText(/8–255/)).toBeInTheDocument();
    const postCallsBefore = fetchMock.mock.calls.filter(
      ([, init]) => init?.method === "POST",
    ).length;
    expect(postCallsBefore).toBe(0);

    await user.clear(screen.getByLabelText("Password", { selector: "input" }));
    await user.type(screen.getByLabelText("Password", { selector: "input" }), "long-enough");
    await submitCreate();
    await waitFor(() => expect(screen.getByText("new@plant")).toBeInTheDocument());
    const createPost = fetchMock.mock.calls.find(
      ([, init]) => init?.method === "POST" && String(init.body).includes("new@plant"),
    );
    expect(createPost?.[1]?.credentials).toBe("same-origin");

    const opRow = screen.getByText("op@plant").closest("tr");
    expect(opRow).not.toBeNull();
    await user.click(within(opRow!).getByRole("button", { name: "Edit" }));
    const actorIdInput = screen.getByLabelText("Actor id", { selector: "input" }) as HTMLInputElement;
    expect(actorIdInput.disabled).toBe(true);
    await user.clear(screen.getByLabelText("Display name", { selector: "input" }));
    await user.type(screen.getByLabelText("Display name", { selector: "input" }), "Updated Op");
    await user.type(
      screen.getByLabelText(/New password/i, { selector: "input" }),
      "rotated-pass",
    );
    await user.click(screen.getByRole("button", { name: "Save changes" }));
    await waitFor(() => expect(screen.getByText("Updated Op")).toBeInTheDocument());
    const editPost = fetchMock.mock.calls.find(
      ([, init]) =>
        init?.method === "POST" &&
        String(init.body).includes("op@plant") &&
        String(init.body).includes("rotated-pass"),
    );
    expect(editPost).toBeDefined();
  });

  it("TC-2 disables after confirm and gates non-admin", async () => {
    mockRole = "VIEWER";
    render(<AccessActorsConsole />);
    expect(screen.getByText(/Admin access required/)).toBeInTheDocument();
    expect(fetchMock).not.toHaveBeenCalled();

    const config = CONSOLE_NAV_GROUPS.find((g) => g.id === "configuration");
    const accessItem = config?.items.find((i) => i.href === "/access");
    expect(accessItem?.adminOnly).toBe(true);
  });

  it("TC-2 disable flow and forbidden list", async () => {
    const user = userEvent.setup();
    fetchMock.mockImplementation(async (input: RequestInfo, init?: RequestInit) => {
      const url = typeof input === "string" ? input : input.url;
      if (url === "/api/access/actors" && (!init || init.method === undefined)) {
        return listResponse([
          {
            actorId: "victim@plant",
            displayName: "Victim",
            role: "OPERATOR",
            enabled: true,
          },
        ]);
      }
      if (url === "/api/access/actors" && init?.method === "POST") {
        return {
          ok: true,
          status: 200,
          json: async () => ({
            actorId: "victim@plant",
            displayName: "Victim",
            role: "OPERATOR",
            enabled: false,
          }),
        };
      }
      return listResponse([]);
    });

    render(<AccessActorsConsole />);
    await waitFor(() => expect(screen.getByText("victim@plant")).toBeInTheDocument());
    await user.click(screen.getByRole("button", { name: "Edit" }));
    await user.click(screen.getByRole("button", { name: "Disable account" }));
    expect(screen.getByText(/revokes all active console sessions/i)).toBeInTheDocument();
    await user.click(screen.getByRole("button", { name: "Confirm disable" }));
    await waitFor(() => expect(screen.getByText("Disabled")).toBeInTheDocument());
  });

  it("TC-2 handles 403 on actor list", async () => {
    fetchMock.mockResolvedValueOnce({
      ok: false,
      status: 403,
      json: async () => ({
        code: "FORBIDDEN",
        message: "Actor role is not permitted for this operation",
        fieldErrors: [],
      }),
    });

    mockRole = "ONBOARDING_ADMIN";
    render(<AccessActorsConsole />);
    await waitFor(() =>
      expect(screen.getByRole("alert")).toHaveTextContent(/not permitted/i),
    );
    expect(within(document.body).queryByRole("button", { name: "Create actor" })).toBeInTheDocument();
  });
});