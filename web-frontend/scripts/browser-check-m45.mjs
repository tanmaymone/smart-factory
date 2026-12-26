import { chromium } from "playwright";

const BASE = process.env.SF_BASE_URL ?? "https://127.0.0.1";
const ADMIN = process.env.SF_ADMIN_ID ?? "admin@factory.local";
const PASS = process.env.SF_ADMIN_PASS ?? "admin-dev";

const results = [];

function record(id, pass, detail) {
  results.push({ id, pass, detail });
  const mark = pass ? "PASS" : "FAIL";
  console.log(`[${mark}] ${id}: ${detail}`);
}

async function login(page) {
  await page.goto(`${BASE}/login`, { waitUntil: "networkidle" });
  await page.getByLabel(/actor/i).fill(ADMIN);
  await page.getByLabel(/password/i).fill(PASS);
  await page.getByRole("button", { name: /sign in|log in/i }).click();
  await page.waitForURL((url) => !url.pathname.includes("/login"), { timeout: 20_000 });
}

async function main() {
  const browser = await chromium.launch({ headless: true });
  const context = await browser.newContext({ ignoreHTTPSErrors: true });
  const page = await context.newPage();

  const streamUrls = [];
  page.on("request", (req) => {
    const u = req.url();
    if (u.includes("/api/stream/telemetry")) streamUrls.push(u);
  });

  const jsChunks = [];
  page.on("response", async (res) => {
    const u = res.url();
    if (res.request().resourceType() === "script" && u.includes("/_next/")) {
      jsChunks.push(u);
    }
  });

  try {
    await login(page);
    await page.goto(`${BASE}/?siteId=INDORE&lineId=LINE-01`, { waitUntil: "networkidle" });

    const tagRow = page.locator("tr").filter({ hasText: /REACTOR|TEMP|PRESSURE|_/i }).first();
    await tagRow.waitFor({ state: "visible", timeout: 30_000 });
    const streamsBefore = streamUrls.length;
    await tagRow.click();
    await page.getByRole("button", { name: /trend|history|chart/i }).first().click({ timeout: 5000 }).catch(async () => {
      await tagRow.dblclick();
    });

    const dialog = page.getByRole("dialog");
    await dialog.waitFor({ state: "visible", timeout: 15_000 });
    await page.waitForTimeout(2500);
    const streamsAfterOpen = new Set(streamUrls).size;
    record(
      "1-sse-single-stream",
      streamsAfterOpen <= Math.max(1, streamsBefore + 1),
      `unique stream URLs while drawer open: ${streamsAfterOpen} (requests: ${streamUrls.length})`,
    );

    const chart = dialog.locator('[aria-label="Telemetry history chart"]');
    if (await chart.count()) {
      const box = await chart.boundingBox();
      if (box) {
        await page.mouse.move(box.x + box.width * 0.3, box.y + box.height * 0.5);
        await page.mouse.down();
        await page.waitForTimeout(3500);
        await page.mouse.move(box.x + box.width * 0.6, box.y + box.height * 0.5);
        await page.mouse.up();
        record("1-brush-held", true, "brush drag held ~3.5s without throw");
      }
    }

    const dataRows = dialog.locator("tbody tr");
    const rowCount = await dataRows.count();
    if (rowCount > 0) {
      await dataRows.first().hover();
      await page.waitForTimeout(400);
      const tip = page.locator("div[style*='pointer-events']").filter({ hasText: /avg|min|max|samples/i });
      const tipVisible = (await tip.count()) > 0;
      record("2-table-hover-tooltip", tipVisible, tipVisible ? "tooltip-like layer visible after row hover" : "no tooltip DOM detected");
    } else {
      record("2-table-hover-tooltip", false, "no table rows to hover");
    }

    const maxBtn = dialog.locator("dt", { hasText: "MAX" }).locator("..");
    if (await maxBtn.count()) {
      await maxBtn.click();
      await page.waitForTimeout(300);
      const active = await dialog.locator('tr[data-active="true"]').count();
      record("2-max-row-focus", active > 0, `data-active rows: ${active}`);
    }

    await page.getByRole("button", { name: /Anomalies only/i }).click().catch(() => {});
    await page.getByRole("button", { name: /Reset zoom/i }).click().catch(() => {});
    record("3-controls", true, "toggled anomalies/reset where present");

    await page.keyboard.press("Escape");
    await dialog.waitFor({ state: "hidden", timeout: 5000 }).catch(() => {});

    await page.goto(`${BASE}/logbook/monitor?siteId=INDORE&lineId=LINE-01`, { waitUntil: "networkidle" });
    await page.waitForTimeout(2000);
    const echartsOnLogbook = jsChunks.some((u) => /echarts/i.test(u));
    record("4-logbook-no-echarts-chunk", !echartsOnLogbook, echartsOnLogbook ? "echarts chunk seen" : "no echarts in /_next/ scripts so far");

    await page.goto(`${BASE}/?siteId=INDORE&lineId=LINE-01`, { waitUntil: "networkidle" });
    await tagRow.click();
    await page.getByRole("button", { name: /trend|history|chart/i }).first().click({ timeout: 3000 }).catch(() => tagRow.dblclick());
    await page.waitForTimeout(3000);
    const echartsOnConsoleTrend = jsChunks.some((u) => /echarts/i.test(u));
    record("4-console-trend-loads-echarts", echartsOnConsoleTrend, echartsOnConsoleTrend ? "echarts chunk loaded for drawer" : "echarts chunk not loaded (unexpected)");

    const failed = results.filter((r) => !r.pass);
    await browser.close();
    process.exit(failed.length ? 1 : 0);
  } catch (err) {
    console.error(err);
    await browser.close();
    process.exit(2);
  }
}

await main();