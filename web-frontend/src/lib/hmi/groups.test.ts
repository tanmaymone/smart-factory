import { describe, expect, it } from "vitest";
import type { HmiElement } from "@/lib/hmiTypes";
import {
  assignGroup,
  expandSelectionIds,
  removeGroup,
  selectionHasGroup,
} from "@/lib/hmi/groups";

const box = (id: string, groupId?: string | null): HmiElement => ({
  type: "STATIC_TEXT_BOX",
  id,
  x: 0,
  y: 0,
  width: 10,
  height: 10,
  z: 0,
  click: { type: "NONE" },
  rules: [],
  text: id,
  groupId: groupId ?? null,
});

describe("hmi groups", () => {
  it("SF-M72 expands selection to group members", () => {
    const elements = [box("a", "g1"), box("b", "g1"), box("c")];
    expect(expandSelectionIds(elements, ["a"])).toEqual(["a", "b"]);
  });

  it("SF-M72 assigns and removes groupId", () => {
    const elements = [box("a"), box("b"), box("c")];
    const grouped = assignGroup(elements, ["a", "b"]);
    const gid = grouped[0]?.groupId;
    expect(gid).toBeTruthy();
    expect(grouped[1]?.groupId).toBe(gid);
    expect(grouped[2]?.groupId).toBeNull();
    const ungrouped = removeGroup(grouped, ["a"]);
    expect(ungrouped.every((el) => el.groupId == null)).toBe(true);
  });

  it("SF-M72 detects grouped selection", () => {
    const elements = [box("a", "g1"), box("b")];
    expect(selectionHasGroup(elements, ["b"])).toBe(false);
    expect(selectionHasGroup(elements, ["a"])).toBe(true);
  });
});