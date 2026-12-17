/**
 * M7.3 shift reports console sign-off (dev stack behind Caddy).
 * Usage: SF_BASE_URL=https://127.0.0.1 node scripts/browser-check-m73-signoff.mjs
 */
import { chromium } from "playwright";

const BASE = process.env.SF_BASE_URL ?? "https://127.0.0.1";
const ADMIN = process.env.SF_ADMIN_ID ?? "admin@factory.local";
const ADMIN_PASS = process.env.SF_ADMIN_PASS ?? "admin-dev";
const VIEWER = process.env.SF_VIEWER_ID ?? "viewer-m73@factory.local";
const VIEWER_PASS = process.env.SF_VIEWER_PASS ?? "viewer-m73dev";
const SITE = process.env.SF_SITE_ID ?? "HOWRAH";
const LINE = process.env.SF_LINE_ID ?? "MX";

const results = [];
function record(id, pass, detail) {
  results.push({ id, pass, detail });
  console.log(`[${pass ? "PASS" : "FAIL"}] ${id}: ${detail}`);
}

async function login(page, actorId, password) {
  await page.goto(`${BASE}/login`, { waitUntil: "networkidle" });
  await page.getByLabel(/user id/i).fill(actorId);
  const pwd = page.getByLabel(/^password$/i);
  if (await pwd.isVisible().catch(() => false)) {
    await pwd.fill(password);
  } else {
    await page.getByRole("button", { name: /continue/i }).click();
    await page.getByLabel(/^password$/i).fill(password);
  }
  await page.getByRole("button", { name: /sign in/i }).click();
  await page.waitForURL((url) => !url.pathname.includes("/login"), { timeout: 30_000 });
}

async function main() {
  const browser = await chromium.launch({ headless: true });
  const context = await browser.newContext({ ignoreHTTPSErrors: true });
  const page = await context.newPage();

  const streamOnShift = [];
  page.on("request", (req) => {
    const u = req.url();
    if (u.includes("/api/stream/telemetry") && page.url().includes("/shift-reports")) {
      streamOnShift.push(u.split("?")[0]);
    }
  });

  try {
    await login(page, ADMIN, ADMIN_PASS);
    const scopeQs = `siteId=${SITE}&lineId=${LINE}`;

    await page.goto(`${BASE}/shift-reports?${scopeQs}`, { waitUntil: "networkidle" });
    await page.getByRole("textbox", { name: /^name$/i }).fill("M73 Playwright Flag Off");
    await page.getByRole("button", { name: /create schedule/i }).click();
    await page.getByText(/mutations are disabled/i).waitFor({ timeout: 15_000 });
    const newDisabled = await page.getByRole("button", { name: /new schedule/i }).isDisabled();
    record("flag-off-mutation-503", newDisabled, "banner + New schedule disabled after 503");

    await page.goto(`${BASE}/shift-reports/runs?${scopeQs}`, { waitUntil: "networkidle" });
    const runsEmpty = await page.getByText(/no runs for this scope/i).isVisible();
    record("flag-off-runs-get", runsEmpty, "runs list loads read-only");

    await page.context().clearCookies();
    await login(page, VIEWER, VIEWER_PASS);
    await page.goto(`${BASE}/shift-reports?${scopeQs}`, { waitUntil: "networkidle" });
    const shiftNav = page.getByRole("link", { name: /^shift reports$/i });
    const navHref = await shiftNav.getAttribute("href");
    const hasCreate = await page.getByRole("button", { name: /new schedule/i }).count();
    const hasRun = await page.getByRole("button", { name: /^run$/i }).count();
    record(
      "viewer-nav-readonly",
      navHref === "/shift-reports" && hasCreate === 0 && hasRun === 0,
      `nav href=${navHref}, create=${hasCreate}, run=${hasRun}`,
    );

    await page.goto(`${BASE}/shift-reports/runs?${scopeQs}`, { waitUntil: "networkidle" });
    const viewerRuns = await page.getByText(/no runs for this scope/i).isVisible();
    record("viewer-runs", viewerRuns, "runs tab read-only");

    await page.goto(`${BASE}/round`, { waitUntil: "networkidle" });
    const hmiNav = await page.getByRole("link", { name: /^hmi$/i }).count();
    const roundText = await page.getByText(/round/i).count();
    record("round-isolation", hmiNav === 0 && roundText > 0, `HMI links=${hmiNav}, round chrome=${roundText}`);

    await page.goto(`${BASE}/shift-reports?${scopeQs}`, { waitUntil: "networkidle" });
    await page.waitForTimeout(1500);
    const uniqueStreams = [...new Set(streamOnShift)];
    record(
      "shift-reports-sse",
      uniqueStreams.length <= 1,
      `EventSource hits on shift-reports: ${uniqueStreams.length} (${uniqueStreams.join(", ") || "none"})`,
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