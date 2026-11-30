import { describe, expect, it, beforeEach, afterEach, vi } from "vitest";
import {
  CHECKLIST_SIGNOFF_KEY,
  checklistProgress,
  domainProgress,
  filterChecklistItems,
  legacySignOffStorageKey,
  loadChecklistSignOff,
  saveChecklistSignOff,
  severityBadgeLabel,
  signOffStorageKey,
  snippetKind,
} from "@/lib/preCutoverChecklist";
import type { PreCutoverChecklistItem } from "@/lib/types";

function item(partial: Partial<PreCutoverChecklistItem> & Pick<PreCutoverChecklistItem, "id">): PreCutoverChecklistItem {
  return {
    category: "OPC_UA_SECURITY",
    title: "t",
    description: "d",
    verificationMethod: "MANUAL_COMMAND",
    verificationCommand: null,
    passCriteria: "",
    severity: "CUTOVER_BLOCKER",
    runnableInCurrentRelease: true,
    milestoneGate: null,
    currentDevPosture: "",
    productionRequirement: "",
    ...partial,
  };
}

function memoryStorage() {
  const map = new Map<string, string>();
  return {
    getItem: (key: string) => map.get(key) ?? null,
    setItem: (key: string, value: string) => {
      map.set(key, value);
    },
    removeItem: (key: string) => {
      map.delete(key);
    },
    clear: () => map.clear(),
    get length() {
      return map.size;
    },
    key: (index: number) => [...map.keys()][index] ?? null,
  };
}

describe("SF-M36 preCutoverChecklist", () => {
  describe("storage", () => {
    beforeEach(() => {
      vi.stubGlobal("localStorage", memoryStorage());
      vi.stubGlobal("sessionStorage", memoryStorage());
    });
    afterEach(() => {
      vi.unstubAllGlobals();
    });

  it("persists sign-off in localStorage by siteId", () => {
    const site = "SITE-COLD";
    saveChecklistSignOff(site, { "OPCUA-SEC-01": true });
    expect(localStorage.getItem(signOffStorageKey(site))).toContain("OPCUA-SEC-01");
    expect(loadChecklistSignOff(site, "LINE-1")).toEqual({ "OPCUA-SEC-01": true });
  });

  it("migrates legacy sessionStorage sign-off once", () => {
    const legacyKey = legacySignOffStorageKey("INDORE", "REACTOR-01");
    sessionStorage.setItem(legacyKey, JSON.stringify({ "MQTT-SEC-01": true }));
    expect(loadChecklistSignOff("INDORE", "REACTOR-01")).toEqual({ "MQTT-SEC-01": true });
    expect(localStorage.getItem(`${CHECKLIST_SIGNOFF_KEY}:INDORE`)).toContain("MQTT-SEC-01");
  });

  it("ignores save when siteId is blank", () => {
    saveChecklistSignOff("  ", { a: true });
    expect(localStorage.length).toBe(0);
  });
  });

  it("computes overall and domain progress", () => {
    const items = [item({ id: "a" }), item({ id: "b", category: "MQTT_BROKER_SECURITY" })];
    const signed = { a: true };
    expect(checklistProgress(items, signed)).toEqual({ checked: 1, total: 2 });
    expect(domainProgress([items[0]], signed)).toEqual({ checked: 1, total: 1 });
    expect(domainProgress([items[1]], signed)).toEqual({ checked: 0, total: 1 });
  });

  it("filters remaining items", () => {
    const items = [item({ id: "a" }), item({ id: "b" })];
    const signed = { a: true };
    expect(filterChecklistItems(items, signed, "all")).toHaveLength(2);
    expect(filterChecklistItems(items, signed, "remaining").map((i) => i.id)).toEqual(["b"]);
  });

  it("maps severity to Required vs Recommended", () => {
    expect(severityBadgeLabel("CUTOVER_BLOCKER")).toBe("Required");
    expect(severityBadgeLabel("DEV_ADVISORY")).toBe("Recommended");
  });

  it("classifies copyable snippets vs prose", () => {
    expect(snippetKind("curl.exe -s http://127.0.0.1:8081/api/edge/status")).toBe("copyable");
    expect(snippetKind("docker compose exec timescaledb psql -U x -c \"SELECT 1\"")).toBe("copyable");
    expect(snippetKind("Review app.opcua.security.policy")).toBe("prose");
    expect(snippetKind(null)).toBe("none");
  });

});