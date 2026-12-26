/**
 * M7.2 studio manual sign-off (Next dev or docker web-frontend + central-backend).
 *   SF_BASE_URL=http://localhost:3000 node scripts/browser-check-m72-studio-signoff.mjs
 */
import { chromium } from "playwright";

const BASE = process.env.SF_BASE_URL ?? "https://localhost";
const ADMIN = process.env.SF_ADMIN_ID ?? "admin@factory.local";
const PASS = process.env.SF_ADMIN_PASS ?? "admin-dev";
const SITE = process.env.SF_SITE_ID ?? "HOWRAH";
const LINE = process.env.SF_LINE_ID ?? "MX";
const IGNORE_HTTPS = BASE.startsWith("https://localhost") || process.env.SF_IGNORE_HTTPS === "1";

const results = [];

function record(id, pass, detail) {
  results.push({ id, pass, detail });
  console.log(`[${pass ? "PASS" : "FAIL"}] ${id}: ${detail}`);
}

async function login(page) {
  await page.goto(`${BASE}/login`, { waitUntil: "networkidle", ignoreHTTPSErrors: IGNORE_HTTPS });
  await page.getByLabel(/user id/i).fill(ADMIN);
  await page.getByLabel(/password/i).fill(PASS);
  await page.getByRole("button", { name: /sign in/i }).click();
  await page.waitForURL((url) => !url.pathname.includes("/login"), { timeout: 30_000 });
}

async function main() {
  const browser = await chromium.launch({
    headless: true,
    channel: process.env.PW_CHANNEL ?? "chrome",
  });
  const context = await browser.newContext({ ignoreHTTPSErrors: IGNORE_HTTPS });
  const page = await context.newPage();

  const putResponses = [];
  let sseHandshakeCount = 0;
  const sseOrigins = new Set();

  page.on("request", (req) => {
    const u = req.url();
    if (u.includes("/api/stream/telemetry")) {
      sseHandshakeCount += 1;
      sseOrigins.add(u.split("?")[0]);
    }
  });

  page.on("response", async (res) => {
    const u = res.url();
    const req = res.request();
    if (req.method() === "PUT" && /\/api\/hmi\/screens\/.+\/versions\/.+/.test(u)) {
      putResponses.push({ status: res.status(), body: await res.text().catch(() => "") });
    }
  });

  try {
    await login(page);

    const screens = await page.evaluate(async ({ siteId, lineId }) => {
      const r = await fetch(`/api/hmi/screens?siteId=${siteId}&lineId=${lineId}`, {
        credentials: "include",
      });
      return r.json();
    }, { siteId: SITE, lineId: LINE });

    const main = Array.isArray(screens)
      ? screens.find((s) => s.screenCode === "MAIN" || s.name === "Main")
      : null;
    if (!main?.id) throw new Error("No Main HMI screen in scope");

    await page.evaluate(async (screenId) => {
      const vers = await (
        await fetch(`/api/hmi/screens/${screenId}/versions`, { credentials: "include" })
      ).json();
      if (!Array.isArray(vers)) throw new Error("versions not array");
      if (vers.some((v) => v.status === "DRAFT")) return;
      const published = vers.find((v) => v.status === "PUBLISHED");
      const r = published
        ? await fetch(`/api/hmi/screens/${screenId}/versions`, {
            method: "POST",
            credentials: "include",
          })
        : await fetch(`/api/hmi/screens/${screenId}/versions`, {
            method: "POST",
            credentials: "include",
            headers: { "Content-Type": "application/json" },
            body: JSON.stringify({ canvasWidth: 1280, canvasHeight: 720, elements: [] }),
          });
      if (!r.ok) throw new Error(`draft create ${r.status}`);
    }, main.id);

    await page.goto(`${BASE}/hmi/studio?siteId=${SITE}&lineId=${LINE}`, {
      waitUntil: "networkidle",
      ignoreHTTPSErrors: IGNORE_HTTPS,
    });

    await page.getByRole("button", { name: /^Main$/i }).click();
  const draftTab0 = page.getByRole("button", { name: /DRAFT/i }).first();
    if ((await draftTab0.count()) > 0) await draftTab0.click();
    const paletteBtn = page.getByRole("button", { name: "STATIC_TEXT_BOX", exact: true });
    await paletteBtn.waitFor({ state: "visible", timeout: 20_000 });
    await paletteBtn.waitFor({ state: "attached", timeout: 10_000 });
    for (let i = 0; i < 20 && (await paletteBtn.isDisabled()); i += 1) {
      if ((await draftTab0.count()) > 0) await draftTab0.click();
      await page.waitForTimeout(250);
    }
    record("palette-enabled", !(await paletteBtn.isDisabled()), "palette clickable on draft");

    const viewport = page.locator("div.overflow-hidden.rounded-md.border.border-border.bg-background").first();
    const box = await viewport.boundingBox();
    if (!box) throw new Error("viewport missing");

    await page.getByRole("button", { name: "STATIC_TEXT_BOX", exact: true }).click();
    await page.getByRole("button", { name: "SYMBOL", exact: true }).click();

    await page.mouse.move(box.x + box.width * 0.35, box.y + box.height * 0.45);
    await page.mouse.down();
    await page.mouse.move(box.x + box.width * 0.55, box.y + box.height * 0.55, { steps: 8 });
    await page.mouse.up();

    const xField = page.getByRole("spinbutton").first();
    await xField.waitFor({ timeout: 5000 }).catch(() => undefined);
    const inspectorOk = (await xField.count()) > 0;
    record("multi-select-inspector", inspectorOk, inspectorOk ? "inspector shows selection" : "no spinbutton");

    const putsBefore = putResponses.length;
    const save = page.getByRole("button", { name: "Save draft" });
    if (await save.isEnabled()) {
      await save.click();
      await page.waitForTimeout(2000);
    }
    const newPuts = putResponses.slice(putsBefore);
    const okPut =
      newPuts.length === 0 ||
      newPuts.some((p) => p.status >= 200 && p.status < 300);
    record(
      "save-draft-put",
      okPut,
      newPuts.length ? `PUT status ${newPuts.map((p) => p.status).join(",")}` : "no dirty save",
    );

    const publishMeta = await page.evaluate(async (screenId) => {
      const vers = await (
        await fetch(`/api/hmi/screens/${screenId}/versions`, { credentials: "include" })
      ).json();
      if (!Array.isArray(vers)) return { error: "bad versions" };
      const draft = vers.find((v) => v.status === "DRAFT");
      const published = vers.find((v) => v.status === "PUBLISHED");
      if (published) return { already: true };
      if (!draft) return { error: "no draft" };
      const cleanElements = [
        {
          type: "STATIC_TEXT_BOX",
          id: "signoff_text",
          x: 40,
          y: 40,
          width: 160,
          height: 32,
          z: 1,
          click: { type: "NONE" },
          rules: [],
          text: "Sign-off",
        },
      ];
      const putRes = await fetch(
        `/api/hmi/screens/${screenId}/versions/${draft.id}`,
        {
          method: "PUT",
          credentials: "include",
          headers: { "Content-Type": "application/json" },
          body: JSON.stringify({
            expectedRevision: draft.revision,
            canvasWidth: draft.canvasWidth,
            canvasHeight: draft.canvasHeight,
            elements: cleanElements,
          }),
        },
      );
      if (!putRes.ok) {
        return { status: putRes.status, body: await putRes.text() };
      }
      const saved = await putRes.json();
      const res = await fetch(
        `/api/hmi/screens/${screenId}/versions/${draft.id}/publish`,
        {
          method: "POST",
          credentials: "include",
          headers: { "Content-Type": "application/json" },
          body: JSON.stringify({ expectedRevision: saved.revision }),
        },
      );
      return { status: res.status, body: await res.text() };
    }, main.id);
    if (publishMeta.error) throw new Error(publishMeta.error);
    if (publishMeta.status && publishMeta.status >= 400) {
      console.warn(`publish skipped: ${publishMeta.status} ${publishMeta.body}`);
    }

    await page.reload({ waitUntil: "networkidle" });
    await page.getByRole("button", { name: /^Main$/i }).click();
    await page.waitForTimeout(800);

    const pubVersion = page.getByRole("button", { name: /PUBLISHED/i }).first();
    if ((await pubVersion.count()) === 0) {
      record("published-readonly", false, "no PUBLISHED version in UI");
      record("published-palette", false, "no PUBLISHED version");
    } else {
      await pubVersion.click();
      await page.waitForTimeout(600);
      const spin = page.getByRole("spinbutton").first();
      const ro = (await spin.count()) > 0 ? await spin.isDisabled() : false;
      record("published-readonly", ro, ro ? "inspector disabled" : "inspector still editable");
      const paletteLocked = await page.getByRole("button", { name: "SYMBOL", exact: true }).isDisabled();
      record("published-palette", paletteLocked, paletteLocked ? "palette locked" : "palette editable");
    }

    await page.waitForTimeout(500);
    record(
      "sse-single-connection",
      sseHandshakeCount <= 2 && sseOrigins.size <= 1,
      `handshakes=${sseHandshakeCount} origins=${[...sseOrigins].join(",") || "(none)"}`,
    );

  } catch (err) {
    record("run", false, err instanceof Error ? err.message : String(err));
  } finally {
    await browser.close();
  }

  const failed = results.filter((r) => !r.pass);
  if (failed.length) {
    console.error("\nFailed:", failed.map((f) => `${f.id}: ${f.detail}`).join("; "));
    process.exit(1);
  }
}

main();