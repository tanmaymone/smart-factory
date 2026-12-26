// @vitest-environment jsdom
import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { HmiStudio } from "@/components/hmi/HmiStudio";

vi.mock("@/lib/streamSession", () => ({
  connectTelemetryStream: vi.fn(() => ({ abort: vi.fn() })),
}));
vi.mock("@/lib/telemetryStreamHub", () => ({
  subscribeTelemetryStream: vi.fn(() => () => undefined),
  setTelemetryStreamScope: vi.fn(),
}));

vi.mock("@/components/AuthProvider", () => ({
  useAuth: () => ({
    state: {
      status: "authenticated",
      user: { role: "ONBOARDING_ADMIN", actorId: "adm", displayName: "Admin" },
    },
    refresh: vi.fn(),
  }),
}));

vi.mock("next/navigation", () => ({
  useSearchParams: () => new URLSearchParams("siteId=INDORE&lineId=LINE-01"),
  useRouter: () => ({ replace: vi.fn() }),
}));

vi.mock("@/hooks/useRegistryCatalogSelection", () => ({
  useRegistryCatalogSelection: () => ({
    selection: { siteId: "INDORE", lineId: "LINE-01" },
    catalog: [],
    catalogLoading: false,
    catalogError: false,
    hasValidLineSelection: true,
    replaceSelection: vi.fn(),
    refreshCatalog: vi.fn(),
    sites: [
      {
        id: "INDORE",
        name: "Indore",
        lifecycle: "ACTIVE",
        lines: [{ id: "LINE-01", name: "Line", lifecycle: "ACTIVE" }],
      },
    ],
    clearSelection: vi.fn(),
    advanceAfterScopeDelete: vi.fn(),
    patchSiteEntityLabels: vi.fn(),
  }),
}));

vi.mock("@/hooks/useEdgeHealth", () => ({
  useEdgeHealth: () => null,
}));

const fetchMock = vi.fn();

const draft = {
  id: "v-draft",
  screenId: "scr-1",
  versionNumber: 2,
  status: "DRAFT",
  revision: 3,
  canvasWidth: 1280,
  canvasHeight: 720,
  hasBackground: false,
  backgroundContentType: null,
  elements: [
    {
      type: "STATIC_TEXT_BOX",
      id: "t1",
      x: 0,
      y: 0,
      width: 100,
      height: 24,
      z: 1,
      click: { type: "NONE" },
      rules: [],
      text: "Hello",
    },
  ],
  referencedTagCodes: [],
  configHash: null,
  ownerActorId: "a",
  createdBy: "a",
  publishedBy: null,
  createdAt: "2026-01-01T00:00:00Z",
  publishedAt: null,
};

async function expandHmiSection(
  user: ReturnType<typeof userEvent.setup>,
  title: string,
) {
  const toggle = await screen.findByRole("button", { name: title });
  if (toggle.getAttribute("aria-expanded") === "false") {
    await user.click(toggle);
  }
}

describe("SF-M72-03", () => {
  beforeEach(() => {
    vi.stubGlobal("fetch", fetchMock);
    fetchMock.mockImplementation((url: string, init?: RequestInit) => {
      if (url.includes("/api/hmi/screens?") && !url.includes("/versions")) {
        return Promise.resolve({
          ok: true,
          json: async () => [
            {
              id: "scr-1",
              siteId: "INDORE",
              lineId: "LINE-01",
              screenCode: "MAIN",
              name: "Main",
              isDefault: true,
              ownerActorId: "a",
              createdAt: "2026-01-01T00:00:00Z",
              updatedAt: "2026-01-01T00:00:00Z",
              publishedVersionNumber: 1,
            },
          ],
        });
      }
      if (url.includes("/versions") && !url.includes("/publish") && init?.method !== "PUT") {
        if (url.endsWith("/versions/v-draft")) {
          return Promise.resolve({ ok: true, json: async () => draft });
        }
        return Promise.resolve({
          ok: true,
          json: async () => [
            { ...draft, id: "v-pub", status: "PUBLISHED", versionNumber: 1, revision: 1 },
            draft,
          ],
        });
      }
      if (init?.method === "PUT") {
        return Promise.resolve({
          status: 409,
          ok: false,
          json: async () => ({
            code: "HMI_VERSION_CONFLICT",
            message: "Revision conflict",
            fieldErrors: [],
          }),
        });
      }
      if (url.includes("/api/telemetry") || url.includes("/api/registry")) {
        return Promise.resolve({ ok: true, json: async () => [] });
      }
      return Promise.resolve({ ok: true, json: async () => [] });
    });
  });

  afterEach(() => {
    cleanup();
    vi.unstubAllGlobals();
  });

  it("surfaces revision conflict on save", async () => {
    const user = userEvent.setup();
    render(<HmiStudio />);
    await expandHmiSection(user, "Screens");
    await user.click(await screen.findByRole("button", { name: "Main" }));
    await waitFor(() => expect(screen.getAllByText("Hello").length).toBeGreaterThan(0));
    await user.click(screen.getByRole("button", { name: "Save draft" }));
    await waitFor(() => expect(screen.getByText(/Revision conflict/i)).toBeInTheDocument());
    const saveBtn = screen.getByRole("button", { name: "Save draft" });
    expect(saveBtn).toBeDisabled();
  });

  it("shows the existing-code banner and keeps the form when create conflicts", async () => {
    const user = userEvent.setup();
    fetchMock.mockImplementation((url: string, init?: RequestInit) => {
      if (init?.method === "POST" && url === "/api/hmi/screens") {
        return Promise.resolve({
          status: 409,
          ok: false,
          json: async () => ({
            code: "HMI_SCREEN_CODE_CONFLICT",
            message: "Screen code already exists",
            fieldErrors: [],
          }),
        });
      }
      if (url.includes("/api/hmi/screens?") && !url.includes("/versions")) {
        return Promise.resolve({
          ok: true,
          json: async () => [
            {
              id: "scr-1",
              siteId: "INDORE",
              lineId: "LINE-01",
              screenCode: "MAIN",
              name: "Main",
              isDefault: true,
              ownerActorId: "a",
              createdAt: "2026-01-01T00:00:00Z",
              updatedAt: "2026-01-01T00:00:00Z",
              publishedVersionNumber: 1,
            },
          ],
        });
      }
      return Promise.resolve({ ok: true, json: async () => [] });
    });

    const unhandled: unknown[] = [];
    const onUnhandled = (event: PromiseRejectionEvent) => {
      unhandled.push(event.reason);
    };
    window.addEventListener("unhandledrejection", onUnhandled);
    try {
      render(<HmiStudio />);
      await expandHmiSection(user, "Screens");
      await user.type(await screen.findByPlaceholderText("screen_code"), "MAIN");
      await user.type(screen.getByPlaceholderText("Name"), "Main again");
      await user.click(screen.getByRole("button", { name: "Create new screen" }));
      await waitFor(() => expect(screen.getByText("Screen code already exists")).toBeInTheDocument());
      expect(screen.getByPlaceholderText("screen_code")).toHaveValue("MAIN");
      expect(screen.getByPlaceholderText("Name")).toHaveValue("Main again");
      expect(unhandled).toEqual([]);
    } finally {
      window.removeEventListener("unhandledrejection", onUnhandled);
    }
  });

  it("opens the new screen and clears the form after create", async () => {
    const user = userEvent.setup();
    const created = {
      id: "scr-2",
      siteId: "INDORE",
      lineId: "LINE-01",
      screenCode: "ALT",
      name: "Alt",
      isDefault: false,
      ownerActorId: "a",
      createdAt: "2026-01-01T00:00:00Z",
      updatedAt: "2026-01-01T00:00:00Z",
      publishedVersionNumber: null,
    };
    fetchMock.mockImplementation((url: string, init?: RequestInit) => {
      if (init?.method === "POST" && url === "/api/hmi/screens") {
        return Promise.resolve({ ok: true, status: 200, json: async () => created });
      }
      if (url.includes("/api/hmi/screens/scr-2/versions")) {
        return Promise.resolve({ ok: true, json: async () => [] });
      }
      if (url.includes("/api/hmi/screens?") && !url.includes("/versions")) {
        return Promise.resolve({
          ok: true,
          json: async () => [
            {
              id: "scr-1",
              siteId: "INDORE",
              lineId: "LINE-01",
              screenCode: "MAIN",
              name: "Main",
              isDefault: true,
              ownerActorId: "a",
              createdAt: "2026-01-01T00:00:00Z",
              updatedAt: "2026-01-01T00:00:00Z",
              publishedVersionNumber: 1,
            },
          ],
        });
      }
      return Promise.resolve({ ok: true, json: async () => [] });
    });

    render(<HmiStudio />);
    await expandHmiSection(user, "Screens");
    await screen.findByRole("button", { name: "Main" });
    await user.type(screen.getByPlaceholderText("screen_code"), "ALT");
    await user.type(screen.getByPlaceholderText("Name"), "Alt");
    await user.click(screen.getByRole("button", { name: "Create new screen" }));
    await waitFor(() => expect(screen.getByRole("button", { name: "Alt" })).toBeInTheDocument());
    expect(screen.getByPlaceholderText("screen_code")).toHaveValue("");
    expect(screen.getByPlaceholderText("Name")).toHaveValue("");
    await waitFor(() =>
      expect(fetchMock).toHaveBeenCalledWith(
        "/api/hmi/screens/scr-2/versions",
        expect.objectContaining({ method: "POST" }),
      ),
    );
    await waitFor(() =>
      expect(fetchMock).toHaveBeenCalledWith(
        "/api/hmi/screens/scr-2/versions",
        expect.objectContaining({ signal: expect.any(AbortSignal) }),
      ),
    );
  });

  it("starts a draft from a published screen and can delete that screen", async () => {
    const user = userEvent.setup();
    const confirmSpy = vi.spyOn(window, "confirm").mockReturnValue(true);
    const published = {
      id: "v-pub",
      screenId: "scr-1",
      versionNumber: 1,
      status: "PUBLISHED",
      revision: 1,
      canvasWidth: 1280,
      canvasHeight: 720,
      hasBackground: false,
      backgroundContentType: null,
      elements: [],
      referencedTagCodes: [],
      configHash: "abc",
      ownerActorId: "a",
      createdBy: "a",
      publishedBy: "a",
      createdAt: "2026-01-01T00:00:00Z",
      publishedAt: "2026-01-01T00:00:00Z",
    };
    const forked = { ...published, id: "v-draft-2", versionNumber: 2, status: "DRAFT", configHash: null, publishedBy: null, publishedAt: null };
    let deleted = false;
    fetchMock.mockImplementation((url: string, init?: RequestInit) => {
      if (init?.method === "DELETE" && url === "/api/hmi/screens/scr-1") {
        deleted = true;
        return Promise.resolve({ ok: true, status: 204 });
      }
      if (init?.method === "POST" && url === "/api/hmi/screens/scr-1/versions") {
        return Promise.resolve({ ok: true, status: 201, json: async () => forked });
      }
      if (init?.method === "PATCH" && url === "/api/hmi/screens/scr-1") {
        const body = JSON.parse(String(init.body)) as { name: string };
        return Promise.resolve({
          ok: true,
          json: async () => ({
            id: "scr-1",
            siteId: "INDORE",
            lineId: "LINE-01",
            screenCode: "MAIN",
            name: body.name,
            isDefault: true,
            ownerActorId: "a",
            createdAt: "2026-01-01T00:00:00Z",
            updatedAt: "2026-01-01T00:00:00Z",
            publishedVersionNumber: 1,
          }),
        });
      }
      if (url.endsWith("/versions/v-pub")) {
        return Promise.resolve({ ok: true, json: async () => published });
      }
      if (url.includes("/versions") && !url.includes("/publish")) {
        return Promise.resolve({ ok: true, json: async () => (deleted ? [] : [published]) });
      }
      if (url.includes("/api/hmi/screens?") && !url.includes("/versions")) {
        return Promise.resolve({
          ok: true,
          json: async () =>
            deleted
              ? []
              : [
                  {
                    id: "scr-1",
                    siteId: "INDORE",
                    lineId: "LINE-01",
                    screenCode: "MAIN",
                    name: "Main",
                    isDefault: true,
                    ownerActorId: "a",
                    createdAt: "2026-01-01T00:00:00Z",
                    updatedAt: "2026-01-01T00:00:00Z",
                    publishedVersionNumber: 1,
                  },
                ],
        });
      }
      return Promise.resolve({ ok: true, json: async () => [] });
    });

    render(<HmiStudio />);
    await expandHmiSection(user, "Screens");
    await user.click(await screen.findByRole("button", { name: "Main" }));
    expect(await screen.findByRole("button", { name: "Duplicate published" })).toBeEnabled();
    expect(screen.getByRole("button", { name: "Blank draft" })).toBeEnabled();
    expect(screen.getByRole("button", { name: "Save draft" })).toBeDisabled();
    expect(screen.queryByRole("button", { name: "Delete draft" })).toBeNull();

    const name = screen.getByLabelText("Screen name");
    await user.clear(name);
    await user.type(name, "Main line");
    await user.click(screen.getByRole("button", { name: "Save name" }));
    await waitFor(() => expect(screen.getByRole("button", { name: "Main line" })).toBeInTheDocument());

    await user.click(screen.getByRole("button", { name: "Duplicate published" }));
    await waitFor(() => expect(screen.getByRole("button", { name: "Save draft" })).toBeEnabled());
    expect(fetchMock).toHaveBeenCalledWith(
      "/api/hmi/screens/scr-1/versions",
      expect.objectContaining({ method: "POST" }),
    );

    await user.click(screen.getByRole("button", { name: "Delete screen" }));
    await waitFor(() => expect(screen.queryByRole("button", { name: "Main line" })).toBeNull());
    expect(confirmSpy).toHaveBeenCalled();
    confirmSpy.mockRestore();
  });

  it("shows archived actions and forks via the fork endpoint", async () => {
    const user = userEvent.setup();
    const archived = {
      id: "v-arch",
      screenId: "scr-1",
      versionNumber: 1,
      status: "ARCHIVED",
      revision: 1,
      canvasWidth: 1280,
      canvasHeight: 720,
      hasBackground: false,
      backgroundContentType: null,
      elements: [],
      referencedTagCodes: [],
      configHash: "deadbeef",
      ownerActorId: "a",
      createdBy: "a",
      publishedBy: "a",
      createdAt: "2026-01-01T00:00:00Z",
      publishedAt: "2026-01-01T00:00:00Z",
    };
    const published = {
      id: "v-pub",
      screenId: "scr-1",
      versionNumber: 2,
      status: "PUBLISHED",
      revision: 1,
      canvasWidth: 1280,
      canvasHeight: 720,
      hasBackground: false,
      backgroundContentType: null,
      elements: [],
      referencedTagCodes: [],
      configHash: "abc",
      ownerActorId: "a",
      createdBy: "a",
      publishedBy: "a",
      createdAt: "2026-01-01T00:00:00Z",
      publishedAt: "2026-01-01T00:00:00Z",
    };
    const forked = {
      ...archived,
      id: "v-draft-3",
      versionNumber: 3,
      status: "DRAFT",
      configHash: null,
      publishedBy: null,
      publishedAt: null,
    };
    const republished = {
      ...archived,
      id: "v-pub-again",
      versionNumber: 4,
      status: "PUBLISHED",
      revision: 1,
    };
    fetchMock.mockImplementation((url: string, init?: RequestInit) => {
      if (url.includes("/api/hmi/screens?") && !url.includes("/versions")) {
        return Promise.resolve({
          ok: true,
          json: async () => [
            {
              id: "scr-1",
              siteId: "INDORE",
              lineId: "LINE-01",
              screenCode: "MAIN",
              name: "Main",
              isDefault: true,
              ownerActorId: "a",
              createdAt: "2026-01-01T00:00:00Z",
              updatedAt: "2026-01-01T00:00:00Z",
              publishedVersionNumber: 2,
            },
          ],
        });
      }
      if (url.endsWith("/versions/v-arch")) {
        return Promise.resolve({ ok: true, json: async () => archived });
      }
      if (url.endsWith("/versions/v-pub")) {
        return Promise.resolve({ ok: true, json: async () => published });
      }
      if (init?.method === "POST" && url.endsWith("/versions/v-arch/fork")) {
        return Promise.resolve({ ok: true, status: 201, json: async () => forked });
      }
      if (init?.method === "POST" && url.endsWith("/versions/v-draft-3/publish")) {
        return Promise.resolve({ ok: true, json: async () => republished });
      }
      if (url.includes("/versions") && !url.includes("/publish") && init?.method !== "POST") {
        return Promise.resolve({
          ok: true,
          json: async () => [republished, published, archived],
        });
      }
      if (url.endsWith("/versions/v-draft-3")) {
        return Promise.resolve({ ok: true, json: async () => forked });
      }
      return Promise.resolve({ ok: true, json: async () => [] });
    });

    render(<HmiStudio />);
    await expandHmiSection(user, "Screens");
    await user.click(await screen.findByRole("button", { name: "Main" }));
    expect(screen.queryByRole("button", { name: "Delete archived" })).toBeNull();
    await user.click(screen.getByRole("button", { name: "v1 ARCHIVED" }));
    expect(screen.queryByRole("button", { name: "Duplicate published" })).toBeNull();
    expect(await screen.findByRole("button", { name: "Draft from this version" })).toBeEnabled();
    expect(screen.getByRole("button", { name: "Publish" })).toBeEnabled();
    expect(screen.getByRole("button", { name: "Delete archived" })).toBeEnabled();
    await user.click(screen.getByRole("button", { name: "Draft from this version" }));
    await waitFor(() =>
      expect(fetchMock).toHaveBeenCalledWith(
        "/api/hmi/screens/scr-1/versions/v-arch/fork",
        expect.objectContaining({ method: "POST" }),
      ),
    );
  });

  it("sets a published screen as the line default", async () => {
    const user = userEvent.setup();
    const row = (
      id: string,
      screenCode: string,
      name: string,
      isDefault: boolean,
      publishedVersionNumber: number | null,
    ) => ({
      id,
      siteId: "INDORE",
      lineId: "LINE-01",
      screenCode,
      name,
      isDefault,
      ownerActorId: "a",
      createdAt: "2026-01-01T00:00:00Z",
      updatedAt: "2026-01-01T00:00:00Z",
      publishedVersionNumber,
    });
    let defaultId = "scr-1";
    fetchMock.mockImplementation((url: string, init?: RequestInit) => {
      if (init?.method === "PATCH" && url === "/api/hmi/screens/scr-2") {
        defaultId = "scr-2";
        return Promise.resolve({
          ok: true,
          json: async () => row("scr-2", "OVER", "Overview", true, 2),
        });
      }
      if (url.includes("/api/hmi/screens?") && !url.includes("/versions")) {
        return Promise.resolve({
          ok: true,
          json: async () => [
            row("scr-1", "MAIN", "Main", defaultId === "scr-1", 1),
            row("scr-2", "OVER", "Overview", defaultId === "scr-2", 2),
            row("scr-3", "DRAFT", "Draft only", false, null),
          ],
        });
      }
      if (url.includes("/versions")) {
        return Promise.resolve({ ok: true, json: async () => [] });
      }
      return Promise.resolve({ ok: true, json: async () => [] });
    });

    render(<HmiStudio />);
    await expandHmiSection(user, "Screens");
    expect(await screen.findByText("Default screen")).toBeInTheDocument();
    await user.click(screen.getByRole("button", { name: "Draft only" }));
    expect(screen.queryByRole("button", { name: "Set as default" })).toBeNull();
    expect(
      screen.getByText("Publish a version to set this as the default screen."),
    ).toBeInTheDocument();

    await user.click(screen.getByRole("button", { name: "Overview" }));
    await user.click(screen.getByRole("button", { name: "Set as default" }));
    await waitFor(() =>
      expect(fetchMock).toHaveBeenCalledWith(
        "/api/hmi/screens/scr-2",
        expect.objectContaining({
          method: "PATCH",
          body: JSON.stringify({ isDefault: true }),
        }),
      ),
    );
    await waitFor(() => expect(screen.queryByRole("button", { name: "Set as default" })).toBeNull());
    expect(screen.getByText("Default screen")).toBeInTheDocument();
    expect(screen.getAllByText("Default screen")).toHaveLength(1);
  });

  it("toggles design focus to hide chrome and screens while keeping widget palette", async () => {
    const user = userEvent.setup();
    render(<HmiStudio />);
    await expandHmiSection(user, "Screens");
    await user.click(await screen.findByRole("button", { name: "Main" }));
    await waitFor(() => expect(screen.getAllByText("Hello").length).toBeGreaterThan(0));
    expect(screen.getByRole("heading", { name: "HMI Studio" })).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Screens" })).toBeInTheDocument();

    await user.click(screen.getByTestId("hmi-design-focus-toggle"));
    expect(screen.queryByRole("heading", { name: "HMI Studio" })).toBeNull();
    expect(screen.queryByRole("button", { name: "Screens" })).toBeNull();
    expect(screen.getByText("Palette")).toBeInTheDocument();
    expect(screen.getByText("Symbols")).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "STATIC_TEXT_BOX" })).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Triangle" })).toBeInTheDocument();
    expect(screen.getByText(/Design focus · Main/i)).toBeInTheDocument();

    await user.click(screen.getByRole("button", { name: "Exit design focus" }));
    expect(screen.getByRole("heading", { name: "HMI Studio" })).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Screens" })).toBeInTheDocument();
  });

  it("shows widget context menu above the design focus overlay", async () => {
    const user = userEvent.setup();
    render(<HmiStudio />);
    await expandHmiSection(user, "Screens");
    await user.click(await screen.findByRole("button", { name: "Main" }));
    await waitFor(() => expect(screen.getAllByText("Hello").length).toBeGreaterThan(0));

    await user.click(screen.getByTestId("hmi-design-focus-toggle"));
    const widget = screen.getAllByText("Hello")[0]!;
    fireEvent.contextMenu(widget, { clientX: 120, clientY: 180 });

    expect(screen.getByRole("menu")).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Duplicate" })).toBeVisible();
  });
});