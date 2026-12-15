# Plant Onboarding Playbook (M3.6)

Operator guide for the `/onboarding` wizard and downloadable equipment templates. For the five-domain **pre-cutover checklist** (playbook + API only; no UI surface), see **Section 1**. For the seeded demo stack, see [DEMO_AND_CONFIG_PLAYBOOK.md](DEMO_AND_CONFIG_PLAYBOOK.md). For **OPC UA external address** on a real PLC (TIA + UaExpert), see [PLC_OPC_UA_EXTERNAL_ADDRESS.md](PLC_OPC_UA_EXTERNAL_ADDRESS.md).

## APIs (Central — `AccessAction.OPEN`)

| Method | Path | Notes |
|--------|------|--------|
| `GET` | `/api/onboarding/templates` | Single starter catalog entry (`reactor`) |
| `GET` | `/api/onboarding/templates/{templateKey}?format=csv\|json` | Optional `siteId`, `lineId`, `endpointUrl`, `download` |
| `GET` | `/api/onboarding/checklist` | Optional `?category=` filter; **no** probe/edge runtime fields |
| `POST` | `/api/onboarding/probe` | Admin only (M3.3); not part of this checklist surface |

Next.js rewrites `/api/onboarding/*` to Central (`BACKEND_ORIGIN`).

## Section 1 — Pre-cutover checklist (five domains)

Domains: `OPC_UA_SECURITY`, `MQTT_BROKER_SECURITY`, `HEARTBEAT_AND_STALENESS`, `TIMESCALEDB_RETENTION`, `EDGE_PROVISIONING`.

All checklist items are runnable against the current stack (broker TLS/ACL, RBAC, OPC UA PKI, heartbeat/staleness, Timescale lifecycle, edge auth). Review each domain before production cutover.

Walk items from this section or `GET /api/onboarding/checklist` (optional `?category=`). There is no in-app checklist UI; keep your own sign-off notes if needed.

## Section 2 — Equipment tag templates

Templates ship under `central-backend/src/main/resources/onboarding/equipment-templates.json`:

- **reactor** (Starter equipment tags) — 5 Prosys-ready tags (`nsu=` addresses, `DRAFT` lifecycle)

CSV uses the exact 19 columns consumed by `POST /api/registry/tags/batch` (`TagBatchCsvParser`). Prefer `nsu=` node ids (not `ns=1;…`).

**Tag Registry workflow:** after onboarding **Endpoint** passes probe, open `/registry` for the same site/line → **Import CSV/JSON** (equipment template bar + paste/upload) → **Probe tags** on the Activate & verify card → **Activate** (parents then OPC UA tags on the tested endpoint).

Example download:

```powershell
curl.exe -s -o reactor-tags.csv "http://localhost:8080/api/onboarding/templates/reactor?format=csv&siteId=SITE-COLD&lineId=REACTOR-01&endpointUrl=opc.tcp://localhost:53530/OPCUA/SimulationServer"
```

## Section 3 — Multi-plant single-host matrix

When running two plant-edge JVMs on one host, isolate:

| Variable | Plant A (example) | Plant B (example) |
|----------|-------------------|-------------------|
| `EDGE_SITE_ID` | `INDORE` | `SITE-COLD` |
| `CENTRAL_BASE_URL` | `http://localhost:8080` | same |
| `EDGE_CONFIG_SNAPSHOT_PATH` | `./data/indore/edge-config.json` | `./data/site-cold/edge-config.json` |
| `EDGE_BUFFER_PATH` | `./data/indore/edge-outbound.db` | `./data/site-cold/edge-outbound.db` |
| `SERVER_PORT` (host map) | `8081` | `8082` |
| `EDGE_MQTT_CLIENT_ID` | `plant-edge-indore` | `plant-edge-site-cold` |
| `APP_ONBOARDING_PROBE_ENABLED` | `false` (enable only during onboarding) | same |

Foreign snapshots are ignored in place; command dispatch drops other sites’ MQTT topics.

## Section 4 — Cold-start empty-DB dry run

1. **Reset infra:** `docker compose down -v && docker compose up -d`
2. **Central:** `APP_REGISTRY_SEED_ENABLED=false`, `APP_BOOTSTRAP_TOKEN`, `APP_ONBOARDING_PROBE_ENABLED=true`, `EDGE_BASE_URL=http://127.0.0.1:8081`
3. **Edge:** `EDGE_SITE_ID=SITE-COLD`, isolated snapshot/buffer paths, unique MQTT client id
4. **UI:** `NEXT_PUBLIC_BOOTSTRAP_TOKEN` → `http://localhost:3000/onboarding` (empty catalog must not crash)
5. **Wizard + registry:** create `SITE-COLD` + `REACTOR-01` → probe Endpoint → import **reactor** template in Tag Registry → probe tags → activate → verify `GET /api/edge/SITE-COLD/config` and live SSE on `/`
6. **Snapshot fallback:** stop Central, restart edge; `GET /api/edge/status` should show `config.source=LOCAL_SNAPSHOT`

### Dev compose drill (same plant path, less wiring)

Use this when the full stack runs in Docker ([`docker-compose.dev.yml`](docker-compose.dev.yml)); it matches steps 5–6 above without host JVMs or bootstrap tokens.

**Prereqs:** Prosys (or PLC) on the host at the compose OPC URL (`opc.tcp://host.docker.internal:53530/OPCUA/SimulationServer` by default). Once: `scripts/Generate-DevTls.ps1`, then:

```powershell
docker compose -f docker-compose.dev.yml up -d --build
```

**Defaults baked in:** `APP_REGISTRY_SEED_ENABLED=false`, `APP_ONBOARDING_PROBE_ENABLED=true`, `EDGE_BASE_URL=http://plant-edge:8081`, `plant-edge` with `EDGE_SITE_ID=SITE-COLD` and bootstrap `EDGE_CONFIG_TOKEN` / MQTT user `edge-SITE-COLD`.

1. Open the dev console (Caddy / `DEV_DOMAIN`, typically `https://sf.local`) and log in (`APP_ADMIN_*`, default `admin@factory.local` / `admin-dev`).
2. `/onboarding` — create site **`SITE-COLD`** and line **`REACTOR-01`** (must match `EDGE_SITE_ID`; both DRAFT).
3. Step 2 — probe the OPC endpoint; Central forwards to `plant-edge`, which dials the server.
4. `/registry` — import **reactor** template → probe tags → activate site, line, and tags.
5. Confirm `plant-edge` diagnostics show central config sync and Live at `/?siteId=SITE-COLD&lineId=REACTOR-01`.

**Reset empty DB:** `docker compose -f docker-compose.dev.yml down -v`. For a second plant, change `EDGE_SITE_ID`, issue a new edge credential and Mosquitto user (see §5); do not enable registry seed.

Automated guardrails: `ColdStartDryRunIT`, `OnboardingTemplateApiIT`, `OnboardingChecklistApiIT`, `MultiPlantProvisioningIsolationTest` (tag `SF-M36`).

## Section 5 — `Commission-Plant.ps1` (API + Mosquitto automation)

[`scripts/Commission-Plant.ps1`](scripts/Commission-Plant.ps1) runs the same **central** sequence as `ColdStartDryRunIT` after you choose a site and line id. It does **not** replace the wizard for OPC probe, checklist sign-off, or starting Java processes.

### Prerequisites

| Requirement | Notes |
|-------------|--------|
| Infra up | `docker compose up -d` (TimescaleDB + Mosquitto TLS `:8883`) |
| Dev TLS once | `.\scripts\Generate-DevTls.ps1` (broker `ca.crt`, central MQTT user) |
| Central running | `APP_REGISTRY_SEED_ENABLED=false` for a true cold start; admin seeded via `APP_ADMIN_*` |
| `curl.exe` | Used for session cookie + JSON/CSV bodies (same as other playbooks) |
| Docker CLI | For `mosquitto_passwd` append and optional broker restart |

### What the script does

1. **Mosquitto** — Appends `user edge-{SiteId}` ACL block (if missing) and sets password (`-MqttEdgePassword` or default `edge-{siteid lower}-dev`). Restarts Mosquitto when ACL changed (or when `-RestartMosquitto`).
2. **Central** — Admin login → create DRAFT site + line (unless `-SkipRegistryCreate`) → download equipment template CSV → `POST /api/registry/tags/batch` (unless `-SkipTags`) → activate site/line/tags (unless `-NoActivate`) → `POST /api/access/edge-credentials` → `GET /api/edge/{siteId}/config` check.
3. **Output** — Prints `plant-edge-service` env vars including **one-time** `EDGE_CONFIG_TOKEN`.

### What it does not do

- Start or restart `central-backend`, `plant-edge-service`, or Next.js  
- `POST /api/onboarding/probe` (run wizard Step 2 or API after edge is up with probe enabled)  
- Pre-cutover checklist (playbook §1 or API)  
- Set `APP_ONBOARDING_PROBE_ENABLED=false` after cutover  

### Usage

Full cold-start example (matches §4 site/line names):

```powershell
cd c:\Users\tanma\Coding\smart-factory
.\scripts\Commission-Plant.ps1 -SiteId SITE-COLD -LineId REACTOR-01
```

Custom plant and template:

```powershell
.\scripts\Commission-Plant.ps1 `
  -SiteId NASHIK `
  -LineId LINE-01 `
  -SiteName "Nashik Plant" `
  -LineName "Reactor Line 1" `
  -TemplateKey utilities `
  -OpcEndpointUrl "opc.tcp://Tanmay:53530/OPCUA/SimulationServer"
```

Registry already created in `/onboarding` Step 1 (only Mosquitto + tags + credential):

```powershell
.\scripts\Commission-Plant.ps1 -SiteId SITE-COLD -LineId REACTOR-01 -SkipRegistryCreate
```

DRAFT tags only (activation via Tag Registry commission card):

```powershell
.\scripts\Commission-Plant.ps1 -SiteId SITE-COLD -LineId REACTOR-01 -NoActivate
```

Re-run on a site that already has Mosquitto ACL/passwd:

```powershell
.\scripts\Commission-Plant.ps1 -SiteId SITE-COLD -LineId REACTOR-01 -SkipMqttProvision -SkipRegistryCreate
```

Admin credentials default to `APP_ADMIN_USERNAME` / `APP_ADMIN_PASSWORD`, then `admin@factory.local` / `admin-dev`.

### After the script

1. Copy printed env vars into the **edge** terminal and start or restart `plant-edge-service` (Prosys or PLC reachable at `-OpcEndpointUrl`).
2. Optional: `http://127.0.0.1:8081/` — OPC + config sync + MQTT.
3. Finish **onboarding Endpoint** (reachability probe) if not already done; complete **pre-cutover checklist** (§1) before **Activate** on Tag Registry.
4. Open Live at `http://localhost:3000/?siteId=<SiteId>&lineId=<LineId>` once telemetry flows.

Guardrail: keep behavior aligned with `ColdStartDryRunIT` (`SF-M36`) when changing the script or registry APIs.