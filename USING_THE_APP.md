# Using the Smart Factory UI

Quick guide after the stack is running. For install order, rejection demos, and registry cutover, see [DEMO_AND_CONFIG_PLAYBOOK.md](DEMO_AND_CONFIG_PLAYBOOK.md). For the field round logbook walkthrough and phone HTTPS setup, see [LOGBOOK_ROUND_PLAYBOOK.md](LOGBOOK_ROUND_PLAYBOOK.md). For recipe commissioning, shadow backtests, Batch AI, and `SF-M67` sign-off, see [RECIPE_AND_BATCH_AI_PLAYBOOK.md](RECIPE_AND_BATCH_AI_PLAYBOOK.md).

## Docker laptop demo (`docker-compose.dev.yml`)

Prerequisites: Docker Desktop, one-time TLS assets from `.\scripts\Generate-DevTls.ps1` (or `scripts/generate-dev-tls.sh`), [Prosys OPC UA Simulation Server](https://prosysopc.com/products/opc-ua-simulation-server/) on the host (security **None + Anonymous**).

```powershell
docker compose -f docker-compose.dev.yml up -d --build
```

To run every automated suite and then build this stack, use `./scripts/dev-test-build-deploy.sh` from the repo root. See [README.md](README.md) § Container deploy for the suite order and `--tests-only` / `--deploy-only`. The script generates dev TLS only when the certs or Mosquitto password file are missing.

### URLs

| What | URL |
|------|-----|
| **Console (via Caddy)** | **https://localhost** or **https://sf.local** after `Generate-DevTls.ps1` (port 80 redirects to HTTPS) |
| **Field round (phone)** | **https://sf.local/round** (trust dev CA on device; see LOGBOOK_ROUND_PLAYBOOK.md) |
| **Default demo scope** | https://localhost/?siteId=INDORE&lineId=LINE-01 |
| **Edge diagnostics** (host only) | http://127.0.0.1:8081/ |

The browser uses Caddy for the UI and `/api/*`; you do not open port `3000` on the host in this layout.

**TLS:** Dev HTTPS uses the private CA from `Generate-DevTls.ps1`. Trust that CA in the browser or accept the warning for local use.

**Prosys from containers:** Default OPC URL is `opc.tcp://host.docker.internal:53530/OPCUA/SimulationServer`. Override with `OPC_UA_ENDPOINT` / `OPC_ENDPOINT_URL` if Prosys advertises a machine hostname (not `localhost`).

### Sign in

Dev compose seeds a bootstrap admin ([`docker-compose.dev.yml`](docker-compose.dev.yml)):

| Field | Default |
|-------|---------|
| Actor ID | `admin@factory.local` |
| Password | `admin-dev` |

That role can use Registry, governed writes, Onboarding, and Audit. Unauthenticated navigation goes to `/login`.

### Live telemetry

1. Start Prosys before or after the stack (edge reconnects if the simulator was down).
2. On http://127.0.0.1:8081/, confirm OPC UA connected and tag rows are present.
3. Open **Live** at `INDORE` / `LINE-01`. The header connection pill should not show disconnected / at-capacity.

Switch site or line with the header controls or query string:

| Scope | Seeded tags |
|-------|-------------|
| `INDORE` / `LINE-01` | `VALVE_101_POS`, `REACTOR_TEMP_C`, `REACTOR_TEMP_SP` |
| `INDORE` / `LINE-02` | `VALVE_201_POS` |
| `PUNE` / `LINE-01` | Same three codes as Indore Line 1 |

Valve bounds **0–100**; setpoint **15–90**. `REACTOR_TEMP_C` is read-only.

### UI routes

| Path | Use |
|------|-----|
| `/` | Live telemetry, quality badges, **Write** on writable tags, row click → history **trend** sheet |
| `/hmi` | Published SCADA screens (live tag binding + widget clicks) |
| `/hmi/studio` | HMI screen editor (draft, publish; `HMI_WRITE` / `HMI_PUBLISH`) |
| `/audit` | Command audit (validation reject, dispatch, ACK, edge failures) |
| `/registry` | Sites, lines, tags, lifecycle (admin) |
| `/onboarding` | OPC probe / commissioning (enabled in dev compose) |
| `/logbook/monitor` | Round logbook supervisor board (catalog + **Unregistered** ad-hoc readings) |
| `/logbook/export` | Readings CSV export (`parameter_source` column) |
| `/round` | Field operator capture (catalog parameters + optional ad-hoc rows on Enter) |

Console logbook admin (catalog, QR, field enrollment, approvals, timeline): see [LOGBOOK_ROUND_PLAYBOOK.md](LOGBOOK_ROUND_PLAYBOOK.md).

### HMI runtime widget clicks

In **HMI Studio**, each widget’s **Click** action applies on **`/hmi`** only (not while editing the canvas):

| Click action | Runtime behavior |
|--------------|------------------|
| `NONE` | Display only |
| `NAVIGATE_SCREEN` | Switch to another screen on the same site/line (`?screen=…`) |
| `OPEN_WRITE_MODAL` | Governed write dialog for the chosen tag (same flow as Live **Write**) |
| `OPEN_TAG_TREND` | Opens the **telemetry history trend** side sheet for that tag (chart, buckets, KPIs — same UI as opening a row on Live) |

### Try a governed write

1. Live → `INDORE` / `LINE-01` → **Write** on `VALVE_101_POS` → target **55**, operator id, reason → submit.
2. Expect **VALIDATED_DISPATCHED**, then live status **ACKED**.
3. Confirm the same command on **Audit** and optionally on the edge UI at `:8081`.

Optional PowerShell helpers (valve position, interlock demo):

```powershell
.\scripts\Prepare-Demo.ps1
.\scripts\Prepare-Demo.ps1 -ValvePosition 75.5
```

See the playbook for out-of-range (**422**), interlock rejection, and shared Prosys node caveats.

### Health check

```powershell
.\scripts\Prepare-Demo.ps1
```

### Common symptoms

| Symptom | What to check |
|---------|----------------|
| Login works, no values | Prosys running; edge OPC on `:8081` |
| Pill unhealthy | `docker compose -f docker-compose.dev.yml ps`; MQTT / edge heartbeat |
| Write **422** | Central validation (range, interlock) — **Audit** + playbook §1.3 |
| **202** then **FAILED_EDGE** | Edge OPC write failed — **Audit** reason |

---

## Host dev (Java + Next on the machine, infra in Docker)

When you run `mvnw` and `npm run dev` instead of full compose images:

| Service | URL |
|---------|-----|
| UI | http://localhost:3000/?siteId=INDORE&lineId=LINE-01 |
| Backend | http://localhost:8080 |
| Edge UI | http://127.0.0.1:8081/ |

Follow [DEMO_AND_CONFIG_PLAYBOOK.md](DEMO_AND_CONFIG_PLAYBOOK.md) §1.1 for start order and pass criteria.