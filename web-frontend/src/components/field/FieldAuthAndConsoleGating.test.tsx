// @vitest-environment jsdom
import { cleanup, render, screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { sanitizeFieldNextPath } from "@/lib/fieldAuthPaths";
import {
  canAdminLogbook,
  canApproveLogbookCorrection,
  canReadLogbook,
  canWriteLogbook,
} from "@/lib/authPolicy";

const mocks = vi.hoisted(() => ({
  routerReplace: vi.fn(),
  refresh: vi.fn().mockResolvedValue(undefined),
  fieldAuthChallenge: vi.fn(),
  fieldAuthVerify: vi.fn(),
  registerOptions: vi.fn(),
  registerVerify: vi.fn(),
  webAuthnGetAssertion: vi.fn(),
  webAuthnCreateCredential: vi.fn(),
  searchParams: new URLSearchParams(),
}));

vi.mock("next/navigation", () => ({
  useRouter: () => ({ replace: mocks.routerReplace, push: vi.fn() }),
  usePathname: () => "/round/sign-in",
  useSearchParams: () => mocks.searchParams,
}));

vi.mock("@/lib/logbookApi", async (importOriginal) => {
  const actual = await importOriginal<typeof import("@/lib/logbookApi")>();
  return {
    ...actual,
    fieldAuthChallenge: mocks.fieldAuthChallenge,
    fieldAuthVerify: mocks.fieldAuthVerify,
    registerOptions: mocks.registerOptions,
    registerVerify: mocks.registerVerify,
  };
});

vi.mock("@/lib/webauthnBrowser", () => ({
  isWebAuthnAvailable: () => true,
  webAuthnGetAssertion: mocks.webAuthnGetAssertion,
  webAuthnCreateCredential: mocks.webAuthnCreateCredential,
  credentialToAssertionPayload: vi.fn().mockReturnValue({
    id: "cred",
    rawId: "raw",
    type: "public-key",
    response: {
      clientDataJSON: "cj",
      authenticatorData: "ad",
      signature: "sig",
      userHandle: null,
    },
  }),
  credentialToRegistrationPayload: vi.fn().mockReturnValue({
    id: "cred",
    rawId: "raw",
    type: "public-key",
    transports: [],
    response: { clientDataJSON: "cj", attestationObject: "ao" },
  }),
}));

vi.mock("@/components/AuthProvider", () => ({
  useAuth: () => ({
    state: { status: "anonymous", user: null },
    refresh: mocks.refresh,
    signOut: vi.fn(),
  }),
}));

describe("SF-M54-04 field auth and console gating", () => {
  beforeEach(() => {
    mocks.routerReplace.mockReset();
    mocks.searchParams = new URLSearchParams();
    mocks.fieldAuthChallenge.mockResolvedValue({
      challengeId: "c1",
      challenge: "Y2g",
      rpId: "localhost",
      timeout: 60000,
      allowCredentials: [],
    });
    mocks.fieldAuthVerify.mockResolvedValue({});
    mocks.webAuthnGetAssertion.mockResolvedValue({ type: "public-key" });
    mocks.registerOptions.mockResolvedValue({
      challenge: "Y2g",
      rp: { id: "localhost", name: "SF" },
      user: { id: "d", name: "n", displayName: "d" },
      pubKeyCredParams: [{ type: "public-key", alg: -7 }],
      timeout: 60000,
      attestation: "none",
      authenticatorSelection: {
        residentKey: "preferred",
        requireResidentKey: false,
        userVerification: "required",
      },
      excludeCredentials: [],
    });
    mocks.registerVerify.mockResolvedValue({});
    mocks.webAuthnCreateCredential.mockResolvedValue({ type: "public-key" });
  });

  afterEach(() => {
    cleanup();
  });

  it("sanitizes ?next= to /round/* only", () => {
    expect(sanitizeFieldNextPath("/round/scan/tok")).toBe("/round/scan/tok");
    expect(sanitizeFieldNextPath("//evil.com")).toBe("/round");
    expect(sanitizeFieldNextPath("/registry")).toBe("/round");
    expect(sanitizeFieldNextPath("/round/sign-in")).toBe("/round");
  });

  it("auth policy roles for logbook", () => {
    expect(canReadLogbook("VIEWER")).toBe(true);
    expect(canWriteLogbook("VIEWER")).toBe(false);
    expect(canWriteLogbook("OPERATOR")).toBe(true);
    expect(canReadLogbook("SUPERVISOR")).toBe(true);
    expect(canAdminLogbook("SUPERVISOR")).toBe(false);
    expect(canAdminLogbook("ONBOARDING_ADMIN")).toBe(true);
    expect(canApproveLogbookCorrection("ONBOARDING_ADMIN")).toBe(true);
    expect(canReadLogbook(null)).toBe(false);
  });

  it("FieldSignInView runs WebAuthn verify and navigates to sanitized next", async () => {
    mocks.searchParams = new URLSearchParams("next=/round/scan/tok-abc");
    const { FieldSignInView } = await import("@/components/field/FieldSignInView");
    const user = userEvent.setup();
    render(<FieldSignInView />);
    await user.click(screen.getByRole("button", { name: /^Unlock with biometrics$/ }));
    await waitFor(() => expect(mocks.webAuthnGetAssertion).toHaveBeenCalled());
    await waitFor(() => expect(mocks.fieldAuthVerify).toHaveBeenCalled());
    await waitFor(() => expect(mocks.refresh).toHaveBeenCalled());
    expect(mocks.routerReplace).toHaveBeenCalledWith("/round/scan/tok-abc");
  });

  it("FieldSignInView enroll flow calls register endpoints", async () => {
    mocks.searchParams = new URLSearchParams("enroll=tok-123");
    const { FieldSignInView } = await import("@/components/field/FieldSignInView");
    const user = userEvent.setup();
    render(<FieldSignInView />);
    await user.click(screen.getByRole("button", { name: /^Enroll this phone$/ }));
    await waitFor(() => expect(mocks.registerOptions).toHaveBeenCalledWith("tok-123"));
    await waitFor(() => expect(mocks.webAuthnCreateCredential).toHaveBeenCalled());
    await waitFor(() => expect(mocks.registerVerify).toHaveBeenCalled());
    expect(mocks.routerReplace).toHaveBeenCalledWith("/round/sign-in");
  });
});