import { describe, expect, it } from "vitest";
import {
  canAdminReports,
  canApproveRecipes,
  canManageActors,
  canManageRegistry,
  canReadConsole,
  canReadRecipes,
  canReadReports,
  canRunOnboardingProbe,
  canWriteCommands,
  canWriteRecipes,
  canAdminShiftReports,
  canReadHmi,
  canReadShiftReports,
  canWriteHmi,
  canPublishHmi,
} from "@/lib/authPolicy";

describe("SF-M72 HMI auth policy", () => {
  it("gates HMI read, write, and publish", () => {
    expect(canReadHmi("VIEWER")).toBe(true);
    expect(canReadHmi(null)).toBe(false);
    expect(canWriteHmi("OPERATOR")).toBe(false);
    expect(canWriteHmi("SUPERVISOR")).toBe(true);
    expect(canWriteHmi("ONBOARDING_ADMIN")).toBe(true);
    expect(canPublishHmi("SUPERVISOR")).toBe(false);
    expect(canPublishHmi("ONBOARDING_ADMIN")).toBe(true);
  });
});

describe("SF-M42 auth policy", () => {
  it("gates roles for console, commands, registry, and probe", () => {
    expect(canWriteCommands("VIEWER")).toBe(false);
    expect(canWriteCommands("OPERATOR")).toBe(true);
    expect(canManageRegistry("OPERATOR")).toBe(false);
    expect(canManageRegistry("ONBOARDING_ADMIN")).toBe(true);
    expect(canManageActors("OPERATOR")).toBe(false);
    expect(canManageActors("ONBOARDING_ADMIN")).toBe(true);
    expect(canRunOnboardingProbe("SUPERVISOR")).toBe(false);
    expect(canRunOnboardingProbe("ONBOARDING_ADMIN")).toBe(true);
    expect(canReadConsole("VIEWER")).toBe(true);
    expect(canReadConsole(null)).toBe(false);
  });

  it("SF-M6R gates recipe roles", () => {
    expect(canReadRecipes("VIEWER")).toBe(true);
    expect(canWriteRecipes("SUPERVISOR")).toBe(true);
    expect(canWriteRecipes("OPERATOR")).toBe(false);
    expect(canApproveRecipes("ONBOARDING_ADMIN")).toBe(true);
    expect(canApproveRecipes("SUPERVISOR")).toBe(false);
  });

  it("SF-RPT gates area report read and admin", () => {
    expect(canReadReports("VIEWER")).toBe(true);
    expect(canReadReports(null)).toBe(false);
    expect(canAdminReports("SUPERVISOR")).toBe(false);
    expect(canAdminReports("ONBOARDING_ADMIN")).toBe(true);
  });

  it("SF-SR gates shift report read and admin", () => {
    expect(canReadShiftReports("VIEWER")).toBe(true);
    expect(canReadShiftReports(null)).toBe(false);
    expect(canAdminShiftReports("SUPERVISOR")).toBe(false);
    expect(canAdminShiftReports("ONBOARDING_ADMIN")).toBe(true);
  });
});