import { describe, expect, it } from "vitest";
import {
  isLogbookOperationsPath,
  isLogbookSetupPath,
  logbookWorkspaceForPath,
} from "@/lib/logbookConsoleRoutes";

describe("SF-UX-NAV logbook console routes", () => {
  it("classifies operations vs setup paths", () => {
    expect(logbookWorkspaceForPath("/logbook/monitor")).toBe("operations");
    expect(logbookWorkspaceForPath("/logbook/export")).toBe("operations");
    expect(logbookWorkspaceForPath("/logbook/reports/formats")).toBe("setup");
    expect(isLogbookOperationsPath("/logbook/timeline")).toBe(true);
    expect(isLogbookSetupPath("/logbook/qr")).toBe(true);
    expect(isLogbookOperationsPath("/logbook/catalog")).toBe(false);
  });
});