// @vitest-environment jsdom
import { cleanup, render, screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { RecipesConsole } from "@/components/recipe/RecipesConsole";
import {
  validateAutoCommandLimits,
  validateDwellCooldown,
  validateRuleCondition,
  createPredicateCondition,
} from "@/lib/recipeRuleAst";
import { RecipeVersionDetailPanel } from "@/components/recipe/RecipeVersionDetailPanel";
import type { RecipeVersionDetailResponse } from "@/lib/recipeTypes";

const fetchMock = vi.fn();
let mockRole = "ONBOARDING_ADMIN";
let mockActorId = "admin-other";

vi.mock("@/components/AuthProvider", () => ({
  useAuth: () => ({
    state: {
      status: "authenticated",
      user: { role: mockRole, displayName: "U", actorId: mockActorId },
    },
    refresh: vi.fn(),
    signOut: vi.fn(),
  }),
}));

vi.mock("next/navigation", () => ({
  useSearchParams: () => new URLSearchParams("siteId=INDORE&lineId=LINE-01"),
  useRouter: () => ({ replace: vi.fn() }),
  usePathname: () => "/recipes",
}));

vi.mock("@/hooks/useRegistryCatalogSelection", () => ({
  useRegistryCatalogSelection: () => ({
    selection: { siteId: "INDORE", lineId: "LINE-01" },
    catalog: [],
    catalogLoading: false,
    catalogError: null,
    hasValidLineSelection: true,
    replaceSelection: vi.fn(),
    refreshCatalog: vi.fn(),
    sites: [],
  }),
}));

describe("SF-M66-01 recipes console", () => {
  beforeEach(() => {
    mockRole = "ONBOARDING_ADMIN";
    mockActorId = "admin-other";
    vi.stubGlobal("fetch", fetchMock);
    fetchMock.mockReset();
    fetchMock.mockImplementation(async (url: string, init?: RequestInit) => {
      if (url.includes("/api/recipes/context/lines/")) {
        return { ok: false, status: 404, json: async () => ({ code: "LINE_PROFILE_NOT_FOUND", message: "missing", fieldErrors: [] }) };
      }
      if (url.includes("/api/recipes/context/tags?")) {
        return { ok: true, json: async () => [] };
      }
      if (url.includes("/api/registry/tags")) {
        return { ok: true, json: async () => [] };
      }
      if (url.includes("/api/recipes?")) {
        return { ok: true, json: async () => [] };
      }
      if (url.includes("/api/recipes/context/lines") && init?.method === "PUT") {
        return {
          ok: true,
          json: async () => ({
            siteId: "INDORE",
            lineId: "LINE-01",
            processType: "Fermentation",
            unitOperations: null,
            utilitiesSummary: null,
            vesselConstraints: null,
            safetyNotes: null,
            ownerActorId: "admin-other",
            updatedAt: "2026-01-01T00:00:00Z",
          }),
        };
      }
      return { ok: true, json: async () => ({}) };
    });
  });

  afterEach(() => cleanup());

  it("SF-M66-01 renders blank profile on LINE_PROFILE_NOT_FOUND", async () => {
    fetchMock.mockImplementation(async (url: string) => {
      if (url.includes("/api/recipes/context/lines/")) {
        return { ok: true, status: 200, json: async () => null };
      }
      if (url.includes("/api/recipes/context/tags")) return { ok: true, json: async () => [] };
      if (url.includes("/api/registry/tags")) return { ok: true, json: async () => [] };
      if (url.includes("/api/recipes?")) return { ok: true, json: async () => [] };
      return { ok: true, json: async () => ({}) };
    });
    render(<RecipesConsole />);
    expect(await screen.findByTestId("profile-not-configured")).toBeTruthy();
  });

  it("SF-M66-01 validates AUTO_COMMAND caps client-side", () => {
    const errors = validateAutoCommandLimits("AUTO_COMMAND", null, null, null);
    expect(errors.length).toBeGreaterThan(0);
    const predicate = {
      ...createPredicateCondition(),
      tagCode: "TC1",
      metric: "D1" as const,
      minR2: 0.9,
    };
    expect(validateRuleCondition(predicate).length).toBe(0);
  });

  it("SF-M66-01 rejects negative dwell/cooldown", () => {
    expect(validateDwellCooldown(-1, 0).length).toBeGreaterThan(0);
    expect(validateDwellCooldown(0, -1).length).toBeGreaterThan(0);
    expect(validateDwellCooldown(0, 0).length).toBe(0);
  });

  it("SF-M66-01 gates self-approval on approve button", () => {
    const version: RecipeVersionDetailResponse = {
      id: "v1",
      recipeId: "r1",
      siteId: "INDORE",
      lineId: "LINE-01",
      recipeCode: "RCP",
      versionNumber: 1,
      status: "DRAFT",
      productFamily: null,
      cqa: [],
      failureModes: [],
      configHash: null,
      createdBy: "admin-self",
      createdAt: "2026-01-01",
      approvedBy: null,
      approvedAt: null,
      phases: [],
      signalWarnings: [
        {
          code: "DEADBAND_COARSE_FOR_SPAN",
          tagCode: "TC1",
          configuredDeadband: 2,
          recommendedMaxDeadband: 0.5,
          windowSec: 60,
          minResolvableD1: 0.1,
          minResolvableD2: 0.01,
          message: "coarse",
        },
      ],
      rules: [],
    };
    mockActorId = "admin-self";
    render(
      <RecipeVersionDetailPanel
        version={version}
        siteId="INDORE"
        lineId="LINE-01"
        tags={[]}
        actorId={mockActorId}
        canWrite
        canApprove
        onRefresh={() => {}}
      />,
    );
    const btn = screen.getByTestId("approve-version");
    expect(btn).toBeDisabled();
    expect(
      screen.getByText("Requires a different ONBOARDING_ADMIN than the draft creator."),
    ).toBeTruthy();
  });
});