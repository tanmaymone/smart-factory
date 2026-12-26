// @vitest-environment jsdom
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import {
  createHmiDraft,
  fetchHmiRuntime,
  forkHmiVersion,
  publishHmiVersion,
  updateHmiDraft,
  removeHmiBackground,
  uploadHmiBackground,
} from "@/lib/hmiApi";

const fetchMock = vi.fn();

describe("SF-M72 hmiApi wire", () => {
  beforeEach(() => {
    vi.stubGlobal("fetch", fetchMock);
    fetchMock.mockResolvedValue({
      ok: true,
      status: 200,
      json: async () => ({ id: "v1", revision: 2 }),
    });
  });

  afterEach(() => {
    vi.unstubAllGlobals();
    fetchMock.mockReset();
  });

  it("fetchHmiRuntime uses screenCode query param with preserved case", async () => {
    await fetchHmiRuntime("INDORE", "LINE-01", "MainPanel");
    const [url] = fetchMock.mock.calls[0] as [string, RequestInit];
    expect(url).toContain("siteId=INDORE");
    expect(url).toContain("lineId=LINE-01");
    expect(url).toContain("screenCode=MainPanel");
    expect(url).not.toMatch(/[?&]screen=/);
  });

  it("createHmiDraft omits JSON Content-Type when cloning with no body", async () => {
    await createHmiDraft("scr-1", null);
    const [, init] = fetchMock.mock.calls[0] as [string, RequestInit];
    expect(init.method).toBe("POST");
    expect(init.body).toBeUndefined();
    expect(init.headers).toBeUndefined();
  });

  it("forkHmiVersion POSTs the fork endpoint without a body", async () => {
    await forkHmiVersion("scr-1", "ver-arch");
    const [url, init] = fetchMock.mock.calls[0] as [string, RequestInit];
    expect(url).toBe("/api/hmi/screens/scr-1/versions/ver-arch/fork");
    expect(init.method).toBe("POST");
    expect(init.body).toBeUndefined();
  });

  it("updateHmiDraft sends application/json body", async () => {
    await updateHmiDraft("scr-1", "ver-1", {
      expectedRevision: 1,
      canvasWidth: 1280,
      canvasHeight: 720,
      elements: [],
    });
    const [, init] = fetchMock.mock.calls[0] as [string, RequestInit];
    expect(init.headers).toEqual({ "Content-Type": "application/json" });
    expect(JSON.parse(String(init.body))).toEqual({
      expectedRevision: 1,
      canvasWidth: 1280,
      canvasHeight: 720,
      elements: [],
    });
  });

  it("publishHmiVersion sends expectedRevision only", async () => {
    await publishHmiVersion("scr-1", "ver-1", { expectedRevision: 7 });
    const [url, init] = fetchMock.mock.calls[0] as [string, RequestInit];
    expect(url).toContain("/publish");
    expect(init.method).toBe("POST");
    expect(JSON.parse(String(init.body))).toEqual({ expectedRevision: 7 });
  });

  it("uploadHmiBackground posts FormData without manual Content-Type", async () => {
    const file = new File([new Uint8Array([1, 2, 3])], "bg.png", { type: "image/png" });
    await uploadHmiBackground("scr-1", "ver-1", file, 4);
    const [url, init] = fetchMock.mock.calls[0] as [string, RequestInit];
    expect(url).toContain("expectedRevision=4");
    expect(init.method).toBe("POST");
    expect(init.body).toBeInstanceOf(FormData);
    expect(init.headers).toBeUndefined();
  });

  it("removeHmiBackground sends DELETE with expectedRevision", async () => {
    await removeHmiBackground("scr-1", "ver-1", 9);
    const [url, init] = fetchMock.mock.calls[0] as [string, RequestInit];
    expect(url).toContain("expectedRevision=9");
    expect(init.method).toBe("DELETE");
  });
});