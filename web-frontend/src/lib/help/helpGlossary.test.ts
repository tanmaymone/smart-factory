import { describe, expect, it } from "vitest";
import { HELP_GLOSSARY, type HelpTermId } from "@/lib/help/glossary";
import { HELP_RESERVED_TERM_PREFIX, HELP_USED_TERM_IDS } from "@/lib/help/helpTermUsage";
import {
  resolveCommandStatusHelpTerm,
  resolveCorrectionStatusHelpTerm,
  resolveEdgeHealthHelpTerm,
  resolveEvidenceReviewHelpTerm,
  resolveHmiVersionHelpTerm,
  resolveLifecycleHelpTerm,
  resolveOriginHelpTerm,
  resolveProtocolHelpTerm,
  resolveQualityHelpTerm,
  resolveRecipeOutcomeHelpTerm,
  resolveShiftAiSummaryStatusHelpTerm,
  resolveShiftDeliveryStatusHelpTerm,
  resolveShiftRunStatusHelpTerm,
  resolveStaleReasonHelpTerm,
} from "@/lib/help/resolveHelpTerm";
import { COMMAND_ORIGIN_TYPES, COMMAND_STATUSES, EDGE_HEALTH_STATUSES } from "@/lib/types";
import type { HelpDomain, HelpScreenId } from "@/lib/help/types";

const DOMAINS: HelpDomain[] = [
  "shell",
  "auth",
  "live",
  "write-command",
  "audit",
  "approvals",
  "registry",
  "onboarding",
  "access",
  "logbook-console",
  "logbook-field",
  "recipes",
  "hmi",
  "shift-reports",
];

const PLACEHOLDER = /\b(TODO|TBD|FIXME)\b/i;

describe("SF-HELP helpGlossary", () => {
  it("every HelpTermId has title, meaning, and functionality", () => {
    for (const id of Object.keys(HELP_GLOSSARY) as HelpTermId[]) {
      const entry = HELP_GLOSSARY[id];
      expect(entry.title.trim().length).toBeGreaterThan(0);
      expect(entry.meaning.trim().length).toBeGreaterThan(0);
      expect(entry.functionality.trim().length).toBeGreaterThan(0);
    }
  });

  it("has no placeholder strings", () => {
    for (const entry of Object.values(HELP_GLOSSARY)) {
      expect(PLACEHOLDER.test(entry.title)).toBe(false);
      expect(PLACEHOLDER.test(entry.meaning)).toBe(false);
      expect(PLACEHOLDER.test(entry.functionality)).toBe(false);
    }
  });

  it("enum resolvers cover known status sets", () => {
    expect(resolveQualityHelpTerm("GOOD")).toBe("enum.quality.GOOD");
    expect(resolveQualityHelpTerm("BAD")).toBe("enum.quality.BAD");
    expect(resolveQualityHelpTerm("UNCERTAIN")).toBe("enum.quality.UNCERTAIN");

    for (const status of COMMAND_STATUSES) {
      expect(resolveCommandStatusHelpTerm(status)).toBe(`enum.command-status.${status}`);
    }

    for (const lifecycle of ["DRAFT", "VERIFIED", "ACTIVE", "ARCHIVED"]) {
      expect(resolveLifecycleHelpTerm(lifecycle)).toBe(`enum.lifecycle.${lifecycle}`);
    }

    for (const protocol of ["OPC_UA", "S7", "MODBUS_TCP", "BACNET_IP"]) {
      expect(resolveProtocolHelpTerm(protocol)).toBe(`enum.protocol.${protocol}`);
    }

    for (const reason of [
      "EDGE_OFFLINE",
      "EDGE_BACKOFF",
      "EDGE_SECURITY_REJECTED",
      "TAG_EXPIRED",
    ]) {
      expect(resolveStaleReasonHelpTerm(reason)).toBe(`enum.stale-reason.${reason}`);
    }

    for (const status of EDGE_HEALTH_STATUSES) {
      expect(resolveEdgeHealthHelpTerm(status)).toBe(`enum.edge-health.${status}`);
    }

    for (const origin of COMMAND_ORIGIN_TYPES) {
      expect(resolveOriginHelpTerm(origin)).toBeTruthy();
    }

    for (const v of ["PENDING", "OK", "NOT_OK", "UNAVAILABLE"]) {
      expect(resolveEvidenceReviewHelpTerm(v)).toBe(`enum.evidence-review.${v}`);
    }

    for (const s of ["PENDING", "APPROVED", "REJECTED"]) {
      expect(resolveCorrectionStatusHelpTerm(s)).toBe(`enum.correction.${s}`);
    }

    expect(resolveRecipeOutcomeHelpTerm("CIRCUIT_TRIPPED")).toBe(
      "enum.recipe-outcome.CIRCUIT_TRIPPED",
    );

    for (const v of ["DRAFT", "PUBLISHED", "ARCHIVED"]) {
      expect(resolveHmiVersionHelpTerm(v)).toBe(`enum.hmi-version.${v}`);
    }

    for (const s of ["CLAIMED", "DISPATCHING", "SENT", "FAILED"]) {
      expect(resolveShiftRunStatusHelpTerm(s)).toBe(`enum.shift-run.${s}`);
    }

    for (const s of ["PENDING", "SKIPPED", "OK", "UNAVAILABLE", "FAILED"]) {
      expect(resolveShiftAiSummaryStatusHelpTerm(s)).toBe(`enum.shift-ai.${s}`);
    }

    for (const s of ["SENT", "SMTP_FAILED"]) {
      expect(resolveShiftDeliveryStatusHelpTerm(s)).toBe(`enum.shift-delivery.${s}`);
    }
  });

  it("unknown enum strings resolve to null", () => {
    expect(resolveQualityHelpTerm("MYSTERY")).toBeNull();
    expect(resolveCommandStatusHelpTerm("NOT_A_STATUS")).toBeNull();
    expect(resolveShiftDeliveryStatusHelpTerm("BOUNCED")).toBeNull();
  });

  it("glossary keys match entry id and taxonomy", () => {
    const screens = new Set<string>();
    for (const [key, entry] of Object.entries(HELP_GLOSSARY)) {
      expect(entry.id).toBe(key);
      expect(DOMAINS).toContain(entry.domain);
      for (const screen of entry.screens) {
        screens.add(screen);
        expect(screen.length).toBeGreaterThan(0);
      }
    }
    expect(screens.size).toBeGreaterThan(0);
    for (const screen of screens) {
      expect(screen).toEqual(expect.any(String));
    }
  });

  it("no orphaned keys outside reserved recipes prefix", () => {
    const used = new Set(HELP_USED_TERM_IDS);
    for (const key of Object.keys(HELP_GLOSSARY) as HelpTermId[]) {
      if (key.startsWith(HELP_RESERVED_TERM_PREFIX)) continue;
      expect(used.has(key)).toBe(true);
    }
  });
});