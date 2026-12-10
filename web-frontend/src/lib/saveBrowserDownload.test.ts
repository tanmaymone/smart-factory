// @vitest-environment jsdom
import { afterEach, describe, expect, it, vi } from "vitest";
import { filenameFromContentDisposition, triggerFileDownload } from "@/lib/saveBrowserDownload";

describe("SF-M54 saveBrowserDownload", () => {
  afterEach(() => {
    vi.useRealTimers();
    vi.unstubAllGlobals();
    vi.restoreAllMocks();
  });

  it("reads the quoted Content-Disposition filename", () => {
    expect(filenameFromContentDisposition('attachment; filename="qr-indore-boiler.zip"', "fallback.zip")).toBe(
      "qr-indore-boiler.zip",
    );
    expect(filenameFromContentDisposition(null, "fallback.zip")).toBe("fallback.zip");
  });

  it("does not revoke the blob URL before the click", () => {
    vi.useFakeTimers();
    const revoke = vi.fn();
    vi.stubGlobal("URL", { ...URL, createObjectURL: vi.fn(() => "blob:qr"), revokeObjectURL: revoke });
    const click = vi.spyOn(HTMLAnchorElement.prototype, "click").mockImplementation(() => {});

    triggerFileDownload(new Blob(["PK"], { type: "application/zip" }), "qr-boiler.zip");

    expect(click).toHaveBeenCalledOnce();
    const anchor = document.body.querySelector("a");
    expect(anchor).toBeNull();
    expect(revoke).not.toHaveBeenCalled();
    vi.advanceTimersByTime(1500);
    expect(revoke).toHaveBeenCalledWith("blob:qr");
  });
});
