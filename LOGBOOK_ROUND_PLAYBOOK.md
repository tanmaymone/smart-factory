# Digital Logbook Round Walkthrough (M5.8–M5.9)

End-to-end operator, supervisor, and admin guide for the Station Shift digital logbook. Manual readings stay in PostgreSQL (`logbook_reading` and related tables) and never enter TimescaleDB `telemetry_history` or MQTT telemetry.

**M5.9:** Operators can record **ad-hoc (unregistered) parameters** on existing equipment—values not defined in the catalog import—using the same ingest API, idempotency, immutability, maker-checker corrections, monitor/timeline/export, and field Enter flow. Ad-hoc rows do **not** get SCADA live telemetry, discrepancy hints, or trend series (catalog parameters only).

For the seeded telemetry/command demo stack, see [DEMO_AND_CONFIG_PLAYBOOK.md](DEMO_AND_CONFIG_PLAYBOOK.md). For plant onboarding, see [PLANT_ONBOARDING_PLAYBOOK.md](PLANT_ONBOARDING_PLAYBOOK.md).

---

## 1. Prerequisites — Dev HTTPS field phone path

Mobile Safari and Chrome block WebAuthn and camera `getUserMedia` on plain HTTP or raw LAN IPs. Use a real hostname over HTTPS with a trusted dev CA.

**Bring-up (before phone testing)**

`Generate-DevTls.ps1` only seeds *missing* `.env` keys. If you previously used `localhost` for logbook URLs, clear or fix these before regenerating certs:

- `PUBLIC_BASE_URL` → `https://sf.local` (or your `DEV_DOMAIN`)
- `LOGBOOK_WEBAUTHN_RP_ID` → bare host (e.g. `sf.local`)
- `LOGBOOK_WEBAUTHN_ALLOWED_ORIGINS` → `https://sf.local`

```powershell
.\scripts\Generate-DevTls.ps1
openssl x509 -in infra/certs/caddy.crt -noout -text | Select-String -Pattern "DNS:|Not After"
```

Pass: `DNS:sf.local`, `DNS:caddy`, leaf **Not After** ~365 days from issue.

```powershell
docker compose -f docker-compose.dev.yml up -d --force-recreate caddy central-backend
```

Recreate **caddy** and **central-backend** so the leaf cert and WebAuthn env vars are picked up (run a full `up -d --build` on first install).

| Step | Action | Pass |
|------|--------|------|
| 1 | Hosts on laptop: `127.0.0.1 sf.local` (`C:\Windows\System32\drivers\etc\hosts`) | `ping sf.local` → loopback |
| 2 | Phone: resolve `sf.local` to laptop **LAN** IP (router DNS/mDNS; Windows hosts alone is not enough on the phone) | Browser opens `https://sf.local` |
| 3 | Phone: install and trust `infra/certs/ca.crt` | Padlock on `https://sf.local` |
| 4 | Stack healthy (Caddy :443, MinIO, central-backend) | Console and `/round` load over HTTPS |
| 5 | Edge diagnostics: `http://127.0.0.1:8081/` only — never via Caddy | Local OPC/MQTT status |

**Console URLs (dev):**

| Role | URL |
|------|-----|
| Console (admin/supervisor) | `https://sf.local/logbook/monitor?siteId=INDORE&lineId=LINE-01` |
| Field round UI | `https://sf.local/round` |
| Field sign-in / enroll | `https://sf.local/round/sign-in` |

Default dev admin: `admin@factory.local` / `admin-dev` (see [USING_THE_APP.md](USING_THE_APP.md)).

---

## 2. Demo scope (one site / line)

Ensure registry site and line are **ACTIVE** (e.g. `INDORE` + `LINE-01` when seed is enabled, or create via `/registry` / `/onboarding`).

Create or verify actors:

| Role | Console login | Field round |
|------|---------------|-------------|
| `ONBOARDING_ADMIN` | Password on `/login` | N/A |
| `OPERATOR` | Optional console | WebAuthn on `/round/sign-in` |
| `SUPERVISOR` | Password on `/login` | Optional field |

Assign operator ↔ supervisor: `/logbook/assignments?siteId=INDORE` (required before supervisor correction requests on assigned operators).

---

## 3. End-to-end workflow

### 3.1 Admin — field credential enrollment

1. Open `https://sf.local/logbook/field-access?siteId=INDORE&lineId=LINE-01`.
2. Select the **OPERATOR** actor → **Issue enrollment token** (TTL optional).
3. Copy **enrollment URL** or scan QR (`{PUBLIC_BASE_URL}/round/sign-in?enroll=...`).
4. On the **operator phone**, open the URL over HTTPS → complete WebAuthn registration (`navigator.credentials.create`, UV required).

### 3.2 Admin — catalog and QR

1. **Catalog:** `/logbook/catalog` → download template, fill `equipment_id`, `area`, `parameter`, `unit`, `min_value`, `max_value` → import for `siteId` + `lineId`.
2. Optional: link live tags via catalog parameter edit or **active-tags** wizard (`/logbook/catalog`).
3. **QR print:** `/logbook/qr` → per-equipment PNG or batch ZIP for the site/line. QR encodes `https://<DEV_DOMAIN>/round/scan/{qr_token}`.

### 3.3 Operator — biometric sign-in and round capture

1. `/round/sign-in` → actor id (optional filter) → WebAuthn verify (UV=true) → redirects to `/round`.
2. **Scan** equipment QR with camera (`/round`) → grant unlocks **Enter** tab (bookmark-only links stay on History/Trends).
3. **Enter:** enter **catalog** parameter values; optionally add **Additional parameters (not in catalog)** (`Add parameter` → name, optional unit, value). Up to 20 ad-hoc names per submission; names must not match an active catalog parameter on that equipment (use the catalog row instead). Mix catalog + ad-hoc in one submit. Optional photo evidence → submit (multipart + `Idempotency-Key` on retry; idempotency dedupes per parameter identity, catalog or ad-hoc).
4. Confirm **no** console sidebar or `ConsoleHeader` chrome (field layout only).
5. **History** shows ad-hoc rows with an **Unregistered** badge; **Request correction** works the same as catalog readings. **Trends** tab remains catalog-only (no series for unregistered names).

### 3.4 Supervisor — monitor and correction request

1. `/logbook/monitor?siteId=INDORE&lineId=LINE-01` — latest readings per catalog parameter plus latest per ad-hoc name; **Unregistered** badge on ad-hoc rows; discrepancy hints only for **catalog** parameters with linked live tags (ad-hoc rows never show discrepancy or trend drill-down).
2. From monitor or history, open **Request correction** (reason + proposed value or delete) → `POST /api/logbook/correction-requests` (approval snapshots ad-hoc name/unit on the correction row).
3. **Pending** requests do **not** change `logbook_reading` until admin approval.

### 3.5 Admin — approvals, audit, export

1. `/logbook/approvals` — approve or reject pending requests (no self-approval).
2. `/logbook/audit` — `correction_requested` / `correction_approved` / `correction_rejected` events.
3. `/logbook/export` — count preview must match DB row count (includes ad-hoc readings); download CSV with UTF-8 BOM, formula-neutralized text values, and column **`parameter_source`** (`registered` | `unregistered`).

### 3.6 Shift timeline (optional)

`/logbook/timeline?siteId=INDORE&lineId=LINE-01` — merged commands, readings (catalog + ad-hoc), and approved corrections.

### 3.7 When to use catalog vs ad-hoc

| Situation | Use |
|-----------|-----|
| Repeatable round parameter for the equipment | Import in **catalog** (enables min/max hints, trends, optional tag linkage) |
| One-off or emergency reading during a round | **Ad-hoc** on Enter (same equipment QR grant) |
| Name already in catalog for that equipment | Catalog row only — server returns `ADHOC_NAME_MATCHES_CATALOG` if you try the same name as ad-hoc |

---

## 4. Verification commands

### 4.1 PostgreSQL (logbook vs Timescale)

```powershell
docker compose -f docker-compose.dev.yml exec timescaledb psql -U smartfactory -d smart_factory -c "SELECT count(*) AS logbook_rows FROM logbook_reading;"
docker compose -f docker-compose.dev.yml exec timescaledb psql -U smartfactory -d smart_factory -c "SELECT count(*) AS telemetry_rows FROM telemetry_history WHERE tag_code LIKE 'LOGBOOK%';"
```

Pass: logbook count matches export count; telemetry has **zero** manual round mirror rows (round data only in `logbook_*`).

### 4.1b Ad-hoc rows after V20 migrate

```sql
SELECT id, parameter_id, adhoc_name, adhoc_unit, parameter_identity, value_text
FROM logbook_reading
WHERE site_id = 'INDORE' AND line_id = 'LINE-01'
ORDER BY recorded_at DESC
LIMIT 10;
```

Pass: every row satisfies XOR—either `parameter_id` set with `adhoc_name`/`adhoc_unit` null, or `parameter_id` null with trimmed `adhoc_name`; `parameter_identity` is `p:{uuid}` or `a:{lowercase name}`.

### 4.2 Correction immutability while pending

```sql
SELECT r.id, r.value_text, c.status
FROM logbook_reading r
LEFT JOIN logbook_correction_request c ON c.reading_id = r.id AND c.status = 'PENDING'
WHERE r.site_id = 'INDORE' AND r.line_id = 'LINE-01';
```

While `status = 'PENDING'`, `value_text` on `r` must be unchanged from submission.

### 4.3 MinIO evidence

After a multipart submission with evidence, `GET /api/logbook/readings/{id}/evidence` returns `image/jpeg`; object key is stored on `logbook_reading.evidence_object_key`.

---

## 5. Manual sign-off checklist (SF-M58)

- [ ] Field phone: WebAuthn sign-in and QR camera scan on `https://<DEV_DOMAIN>` (not `http://` or raw IP).
- [ ] `/round/*` has zero `ConsoleHeader` / console sidebar; only **Enter | History | Trends** tabs on scan page.
- [ ] Multipart evidence upload succeeds; **duplicate `Idempotency-Key`** replay returns 200 with `deduplicatedCount` > 0, no extra DB rows.
- [ ] Pending correction: `logbook_reading` unchanged until admin approves on `/logbook/approvals`.
- [ ] Approval visible on `/logbook/audit`; DELETE approval retains correction snapshot + MinIO blob.
- [ ] Export count on `/logbook/export` matches non-deleted `logbook_reading` rows for scope (catalog + ad-hoc).
- [ ] `telemetry_history` has no round-ingest leakage from logbook submissions.
- [ ] **M5.9:** Submit mixed catalog + ad-hoc on Enter; History shows **Unregistered** on ad-hoc only; monitor lists ad-hoc without discrepancy/trend; CSV has `parameter_source=unregistered` for those rows.
- [ ] **M5.9 upgrade:** On DB that already had readings before deploy, Flyway **V20** applied with no constraint errors (`parameter_identity` backfill on existing catalog rows).