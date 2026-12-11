import { describe, expect, it } from "vitest";
import {
  DEFAULT_LINE_LABEL,
  DEFAULT_SITE_LABEL,
  entityLabelPatternOk,
  normalizeEntityLabel,
  customizeDisplayLabelsSummary,
  entityLabelPlural,
  registerNewScopeModeLabel,
  registryCreateScopeLine,
  resolveEntityLabels,
  scopePairEmptyMessage,
  stepOneTitle,
} from "@/lib/entityLabels";

describe("SF-LABEL entity labels", () => {
  it("falls back to Site and Line when labels are missing", () => {
    expect(resolveEntityLabels(null)).toEqual({
      siteLabel: DEFAULT_SITE_LABEL,
      lineLabel: DEFAULT_LINE_LABEL,
    });
    expect(normalizeEntityLabel("  ", DEFAULT_SITE_LABEL)).toBe(DEFAULT_SITE_LABEL);
    expect(normalizeEntityLabel("  Plant  ", DEFAULT_SITE_LABEL)).toBe("Plant");
  });

  it("accepts hyphenated and spaced words", () => {
    expect(entityLabelPatternOk("Shop Floor")).toBe(true);
    expect(entityLabelPatternOk("HVAC-Zone")).toBe(true);
    expect(entityLabelPatternOk("Line1")).toBe(false);
    expect(entityLabelPatternOk("Plant!")).toBe(false);
  });

  it("builds step one title with lowercased line word", () => {
    expect(stepOneTitle({ siteLabel: "Plant", lineLabel: "Area" })).toBe("Plant & area");
  });

  it("builds registry create scope line from custom labels", () => {
    expect(
      registryCreateScopeLine(
        { siteLabel: "Plant", lineLabel: "Area" },
        "HOWRAH",
        "MX_01",
      ),
    ).toBe("This tag will be added to Plant HOWRAH / Area MX_01.");
  });

  it("pluralizes facility and builds scoped copy from custom labels", () => {
    const labels = { siteLabel: "Plant", lineLabel: "Station" };
    expect(entityLabelPlural("Facility")).toBe("facilities");
    expect(registerNewScopeModeLabel(labels)).toBe("Register new plant / station");
    expect(customizeDisplayLabelsSummary(labels)).toBe("Customize display labels (Plant / Station)");
    expect(scopePairEmptyMessage(labels)).toBe("No tag mappings for this plant and station.");
  });
});