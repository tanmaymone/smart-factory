// @vitest-environment jsdom
import { cleanup, render, screen, within } from "@testing-library/react";
import { afterEach, describe, expect, it, vi } from "vitest";
import { ConsoleSidebar } from "@/components/ConsoleSidebar";
import { FieldLogbookLayout } from "@/components/field/FieldLogbookLayout";

vi.mock("@/components/AuthProvider", () => ({
  useAuth: () => ({
    state: { status: "authenticated", user: { role: "SUPERVISOR", displayName: "Sup" } },
    refresh: vi.fn(),
    signOut: vi.fn(),
  }),
}));

vi.mock("next/navigation", () => ({
  usePathname: () => "/hmi",
  useSearchParams: () => new URLSearchParams("siteId=INDORE&lineId=LINE-01"),
}));

describe("SF-M72-04", () => {
  afterEach(() => cleanup());

  it("propagates siteId and lineId into HMI nav links", () => {
    render(<ConsoleSidebar />);
    const link = screen.getByRole("link", { name: "HMI" });
    expect(link.getAttribute("href")).toBe("/hmi?siteId=INDORE&lineId=LINE-01");
    expect(screen.getByRole("link", { name: "HMI Studio" })).toBeInTheDocument();
  });

  it("isolates field layout from console HMI chrome", () => {
    render(
      <FieldLogbookLayout>
        <p>Field body</p>
      </FieldLogbookLayout>,
    );
    expect(screen.getByText("Round logbook")).toBeInTheDocument();
    const main = screen.getByText("Field body").closest("main");
    expect(main).toBeTruthy();
    expect(within(main!).queryByText("HMI")).toBeNull();
    expect(within(main!).queryByText("HMI Studio")).toBeNull();
  });
});