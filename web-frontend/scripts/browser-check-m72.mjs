/**
 * M7.2 console HMI sign-off (requires Next dev + central-backend + MinIO).
 * Usage:
 *   SF_BASE_URL=http://localhost:3000 node scripts/browser-check-m72.mjs
 */
import { chromium } from "playwright";

const BASE = process.env.SF_BASE_URL ?? "http://localhost:3000";
const ADMIN = process.env.SF_ADMIN_ID ?? "admin@factory.local";
const PASS = process.env.SF_ADMIN_PASS ?? "admin-dev";

const results = [];

function record(id, pass, detail) {
  results.push({ id, pass, detail });
  console.log(`[${pass ? "PASS" : "FAIL"}] ${id}: ${detail}`);
}

async function login(page) {
  await page.goto(`${BASE}/login`, { waitUntil: "networkidle" });
  await page.getByLabel(/user id/i).fill(ADMIN);
  await page.getByLabel(/password/i).fill(PASS);
  await page.getByRole("button", { name: /sign in/i }).click();
  await page.waitForURL((url) => !url.pathname.includes("/login"), { timeout: 30_000 });
}

async function main() {
  const browser = await chromium.launch({ headless: true });
  const page = await browser.newPage();

  const runtimeUrls = [];
  const streamUrls = new Set();
  page.on("request", (req) => {
    const u = req.url();
    if (u.includes("/api/hmi/runtime")) runtimeUrls.push(u);
    if (u.includes("/api/stream/telemetry")) streamUrls.add(u.split("?")[0]);
  });

  try {
    await login(page);
    await page.goto(`${BASE}/?siteId=INDORE&lineId=LINE-01`, { waitUntil: "networkidle" });
    await page.goto(`${BASE}/hmi?siteId=INDORE&lineId=LINE-01`, { waitUntil: "networkidle" });
    await page.goto(`${BASE}/hmi/studio?siteId=INDORE&lineId=LINE-01`, {
      waitUntil: "networkidle",
    });

    record(
      "sse-single-origin",
      streamUrls.size <= 1,
      `telemetry stream origins: ${[...streamUrls].join(", ") || "(none)"}`,
    );

    const badRuntime = runtimeUrls.find(
      (u) => /[?&]screen=/.test(u) && !u.includes("screenCode="),
    );
  const goodRuntime = runtimeUrls.some(
      (u) => u.includes("siteId=INDORE") && u.includes("lineId=LINE-01"),
    );
    record(
      "runtime-query-contract",
      !badRuntime && goodRuntime,
      runtimeUrls[runtimeUrls.length - 1] ?? "(no runtime fetch)",
    );

    await page.goto(`${BASE}/round`, { waitUntil: "networkidle" });
    const hasHmiNav = await page.getByRole("link", { name: "HMI" }).count();
    const hasRound = await page.getByText(/round logbook/i).count();
    record(
      "field-isolation",
      hasRound > 0 && hasHmiNav === 0,
      `Round chrome without console HMI link`,
    );
  } catch (err) {
    record("run", false, err instanceof Error ? err.message : String(err));
  } finally {
    await browser.close();
  }

  const failed = results.filter((r) => !r.pass);
  process.exit(failed.length ? 1 : 0);
}

main();