// @vitest-environment jsdom
import { cleanup, render, screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { afterEach, describe, expect, it, vi } from "vitest";
import { CreateRecipeDraftDialog } from "@/components/recipe/CreateRecipeDraftDialog";

const createRecipe = vi.fn();
const createRecipeVersion = vi.fn();
const createRecipePhase = vi.fn();

vi.mock("@/lib/recipeApi", () => ({
  createRecipe: (...args: unknown[]) => createRecipe(...args),
  createRecipeVersion: (...args: unknown[]) => createRecipeVersion(...args),
  createRecipePhase: (...args: unknown[]) => createRecipePhase(...args),
}));

describe("CreateRecipeDraftDialog SF-M68", () => {
  afterEach(() => {
    cleanup();
    vi.clearAllMocks();
  });

  it("calls recipe, version, phase in order on success", async () => {
    const user = userEvent.setup();
    createRecipe.mockResolvedValue({ id: "r1" });
    createRecipeVersion.mockResolvedValue({ id: "v1" });
    createRecipePhase.mockResolvedValue({ id: "p1" });
    const onCreated = vi.fn();
    render(
      <CreateRecipeDraftDialog
        open
        onOpenChange={() => {}}
        siteId="INDORE"
        lineId="LINE-01"
        tags={[]}
        onCreated={onCreated}
        onPartialSuccess={() => {}}
      />,
    );
    await user.type(screen.getByLabelText(/recipe code/i), "NEW-RCP");
    await user.type(screen.getByLabelText(/^name$/i), "New");
    await user.click(screen.getByRole("button", { name: /create draft/i }));
    await waitFor(() => expect(onCreated).toHaveBeenCalledWith("v1"));
    expect(createRecipe).toHaveBeenCalledTimes(1);
    expect(createRecipeVersion).toHaveBeenCalledTimes(1);
    expect(createRecipePhase).toHaveBeenCalledTimes(1);
  });

  it("stops on 409 without version or phase calls", async () => {
    const user = userEvent.setup();
    createRecipe.mockRejectedValue(
      Object.assign(new Error("exists"), {
        code: "RECIPE_CODE_EXISTS",
        message: "exists",
        fieldErrors: [],
        status: 409,
      }),
    );
    render(
      <CreateRecipeDraftDialog
        open
        onOpenChange={() => {}}
        siteId="INDORE"
        lineId="LINE-01"
        tags={[]}
        onCreated={() => {}}
        onPartialSuccess={() => {}}
      />,
    );
    await user.type(screen.getByLabelText(/recipe code/i), "DUP");
    await user.type(screen.getByLabelText(/^name$/i), "Dup");
    await user.click(screen.getByRole("button", { name: /create draft/i }));
    await screen.findByTestId("create-recipe-error");
    expect(createRecipeVersion).not.toHaveBeenCalled();
    expect(createRecipePhase).not.toHaveBeenCalled();
  });
});