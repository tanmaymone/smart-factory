import { describe, expect, it, beforeEach, afterEach, vi } from "vitest";
import { tokenizeTechnicalText } from "@/lib/checklistTechnicalText";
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
  splitPassCriteria,
  interpolateChecklistSiteId,
  formatSnippetForShell,
  snippetContextLabel,
  buildSignOffMarkdown,
  devSimulatorNoteLabel,
  applyStepRelevantFilter,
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

  it("filters remaining and verified items", () => {
    const items = [item({ id: "a" }), item({ id: "b" })];
    const signed = { a: true };
    expect(filterChecklistItems(items, signed, "all")).toHaveLength(2);
    expect(filterChecklistItems(items, signed, "remaining").map((i) => i.id)).toEqual(["b"]);
    expect(filterChecklistItems(items, signed, "verified").map((i) => i.id)).toEqual(["a"]);
  });

  it("applies step-relevant category filter", () => {
    const items = [
      item({ id: "opc", category: "OPC_UA_SECURITY" }),
      item({ id: "edge", category: "EDGE_PROVISIONING" }),
    ];
    const step2 = applyStepRelevantFilter(items, 2, true);
    expect(step2.map((i) => i.id)).toEqual(["opc"]);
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

  it("splits pass criteria on semicolons", () => {
    expect(splitPassCriteria("a; b;")).toEqual(["a", "b"]);
    expect(splitPassCriteria("")).toEqual([]);
  });

  it("interpolates siteId placeholders only", () => {
    const cmd = 'curl "http://x?siteId=<siteId>&other={siteId}&shell=${HOME}"';
    expect(interpolateChecklistSiteId(cmd, "INDORE")).toBe(
      'curl "http://x?siteId=INDORE&other=INDORE&shell=${HOME}"',
    );
    expect(interpolateChecklistSiteId(cmd, "")).toBe(cmd);
  });

  it("formatSnippetForShell preserves quoted PowerShell env vars", () => {
    const bashCmd =
      'mosquitto_sub -u "$MQTT_HEALTH_USERNAME" -P "$MQTT_HEALTH_PASSWORD"';
    expect(formatSnippetForShell("curl.exe -s http://x", "bash")).toBe("curl -s http://x");
    expect(formatSnippetForShell(bashCmd, "powershell")).toContain('"$env:MQTT_HEALTH_USERNAME"');
    expect(formatSnippetForShell(bashCmd, "powershell")).toContain('"$env:MQTT_HEALTH_PASSWORD"');
  });

  it("snippetContextLabel detects broker and loopback", () => {
    expect(snippetContextLabel("curl http://127.0.0.1:8081/x")).toMatch(/plant PC/i);
    expect(
      snippetContextLabel(
        'mosquitto_sub -h localhost -p 8883 -u "$MQTT_HEALTH_USERNAME"',
      ),
    ).toMatch(/broker/i);
  });

  it("buildSignOffMarkdown includes actor and items", () => {
    const items = [item({ id: "a", title: "Alpha" }), item({ id: "b", title: "Beta" })];
    const md = buildSignOffMarkdown(items, { a: true }, "INDORE", "op@plant", "2026-01-01T00:00:00.000Z");
    expect(md).toContain("INDORE");
    expect(md).toContain("**Reviewed by:** op@plant");
    expect(md).toContain("[x] **Alpha**");
    expect(md).toContain("[ ] **Beta**");
  });

  it("devSimulatorNoteLabel avoids non-prod gate wording", () => {
    const note = devSimulatorNoteLabel("local Prosys only", "");
    expect(note).toMatch(/simulator|differs/i);
    expect(note).not.toMatch(/not a production gate/i);
  });

  describe("tokenizeTechnicalText", () => {
    it("tokenizes underscored codes but not bare acronyms", () => {
      const segments = tokenizeTechnicalText("OPC UA uses PKI_CONFIG_INVALID and TLS");
      const tokens = segments.filter((s) => s.type === "token").map((s) => s.value);
      expect(tokens).toContain("PKI_CONFIG_INVALID");
      expect(tokens).not.toContain("OPC");
      expect(tokens).not.toContain("TLS");
    });

    it("matches infra paths", () => {
      const segments = tokenizeTechnicalText("See infra/mosquitto/mosquitto.conf");
      expect(segments.some((s) => s.type === "token" && s.value.startsWith("infra/"))).toBe(true);
    });
  });
});