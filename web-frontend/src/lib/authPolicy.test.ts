import { describe, expect, it } from "vitest";
import {
  canAdminLogbook,
  canApproveLogbookCorrection,
  canApproveRecipes,
  canManageActors,
  canManageRegistry,
  canOperateBatchAi,
  canOperateBatches,
  canReadBatchAi,
  canReadConsole,
  canReadLogbook,
  canReadRecipes,
  canRunOnboardingProbe,
  canWriteAutomationPolicy,
  canWriteCommands,
  canWriteLogbook,
  canWriteRecipes,
  canRequestLogbookCorrection,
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

  it("SF-M66 gates recipe, batch, and automation policy roles", () => {
    expect(canReadRecipes("VIEWER")).toBe(true);
    expect(canWriteRecipes("SUPERVISOR")).toBe(true);
    expect(canWriteRecipes("OPERATOR")).toBe(false);
    expect(canApproveRecipes("ONBOARDING_ADMIN")).toBe(true);
    expect(canApproveRecipes("SUPERVISOR")).toBe(false);
    expect(canOperateBatches("OPERATOR")).toBe(true);
    expect(canReadBatchAi("VIEWER")).toBe(true);
    expect(canOperateBatchAi("VIEWER")).toBe(false);
    expect(canWriteAutomationPolicy("SUPERVISOR")).toBe(true);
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

  it("SF-SR gates shift report read and admin", () => {
    expect(canReadShiftReports("VIEWER")).toBe(true);
    expect(canReadShiftReports(null)).toBe(false);
    expect(canAdminShiftReports("SUPERVISOR")).toBe(false);
    expect(canAdminShiftReports("ONBOARDING_ADMIN")).toBe(true);
  });
});