import { describe, expect, it } from "vitest";
import {
  canAdminLogbook,
  canApproveLogbookCorrection,
  canManageRegistry,
  canReadConsole,
  canReadLogbook,
  canRunOnboardingProbe,
  canWriteCommands,
  canWriteLogbook,
  canRequestLogbookCorrection,
} from "@/lib/authPolicy";

describe("SF-M42 auth policy", () => {
  it("gates roles for console, commands, registry, and probe", () => {
    expect(canWriteCommands("VIEWER")).toBe(false);
    expect(canWriteCommands("OPERATOR")).toBe(true);
    expect(canManageRegistry("OPERATOR")).toBe(false);
    expect(canManageRegistry("ONBOARDING_ADMIN")).toBe(true);
    expect(canRunOnboardingProbe("SUPERVISOR")).toBe(false);
    expect(canRunOnboardingProbe("ONBOARDING_ADMIN")).toBe(true);
    expect(canReadConsole("VIEWER")).toBe(true);
    expect(canReadConsole(null)).toBe(false);
  });

  it("SF-M54 gates logbook capabilities by role", () => {
    expect(canReadLogbook("VIEWER")).toBe(true);
    expect(canWriteLogbook("VIEWER")).toBe(false);
    expect(canWriteLogbook("OPERATOR")).toBe(true);
    expect(canAdminLogbook("SUPERVISOR")).toBe(false);
    expect(canAdminLogbook("ONBOARDING_ADMIN")).toBe(true);
    expect(canApproveLogbookCorrection("ONBOARDING_ADMIN")).toBe(true);
    expect(canReadLogbook(null)).toBe(false);
    expect(canRequestLogbookCorrection("OPERATOR")).toBe(true);
    expect(canRequestLogbookCorrection("SUPERVISOR")).toBe(true);
    expect(canRequestLogbookCorrection("VIEWER")).toBe(false);
  });
});