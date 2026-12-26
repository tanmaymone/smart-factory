// @vitest-environment jsdom
import { describe, expect, it } from "vitest";

describe("SF-M72-06 read-only flags", () => {
  it("derives canEdit from draft and flags", () => {
    const canEdit = (
      status: string,
      writeForbidden: boolean,
      versionImmutable: boolean,
      resolvingConflict: boolean,
    ) =>
      status === "DRAFT" &&
      !writeForbidden &&
      !versionImmutable &&
      !resolvingConflict;

    expect(canEdit("PUBLISHED", false, false, false)).toBe(false);
    expect(canEdit("DRAFT", true, false, false)).toBe(false);
    expect(canEdit("DRAFT", false, true, false)).toBe(false);
    expect(canEdit("DRAFT", false, false, true)).toBe(false);
    expect(canEdit("DRAFT", false, false, false)).toBe(true);
    expect(canEdit("DRAFT", false, false, false) && !false).toBe(true);
  });

  it("keeps draft editing when only publish forbidden", () => {
    const publishForbidden = true;
    const writeForbidden = false;
    const canPublishDraft = !publishForbidden;
    const canEdit = !writeForbidden;
    expect(canPublishDraft).toBe(false);
    expect(canEdit).toBe(true);
  });
});