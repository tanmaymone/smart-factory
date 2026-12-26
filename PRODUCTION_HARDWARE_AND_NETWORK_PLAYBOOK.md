# Production Hardware & Network Playbook

Procurement and cutover reference for **cloud (Hetzner)** + **plant edge** deployments. Complements [PLANT_ONBOARDING_PLAYBOOK.md](PLANT_ONBOARDING_PLAYBOOK.md) (wizard/checklist) and [infra/backup/BACKUP_AND_RESTORE_RUNBOOK.md](infra/backup/BACKUP_AND_RESTORE_RUNBOOK.md).

## Topology (two machines)

```
[PLC / OPC UA]  <--LAN-->  [Edge PC]  --outbound HTTPS + MQTTS-->  [Cloud VM]
Operators      --HTTPS-->  (optional Cloudflare) --> Caddy :443 --> UI + API + SSE
```

- **Cloud:** `docker-compose.cloud.yml` — TimescaleDB, Mosquitto (MQTTS), MinIO, central-backend, web-frontend, Caddy.
- **Edge (per site):** `docker-compose.edge.yml` — one `plant-edge` container per plant (`EDGE_MQTT_CLIENT_ID` unique).
- **Live SCADA UI** (SSE) runs on the **cloud** app. Edge local UI is diagnostics only: `http://127.0.0.1:8081/` on the plant PC.
- During **WAN outage**, edge buffers telemetry locally; cloud shows site **stale/offline** until MQTT reconnects and replay completes.

## Hardware sizing

| Role | RAM | Disk | CPU | Notes |
|------|-----|------|-----|--------|
| **Cloud (baseline)** | **4 GB** | **40 GB** | ~3 vCPU shared | **Hetzner CX23** (or current equivalent). Tuned in `docker-compose.cloud.yml` + `.cursor/rules/production-constraints.mdc`. |
| **Cloud (heavy)** | **8 GB** max typical | **80 GB** or volume | — | Many tags, many concurrent operators, optional `CACHE_MODE=redis`. Watch disk (Timescale + MinIO + backups abort at **75%** usage). |
| **Edge (per site)** | **4 GB** recommended (**2 GB** min on lean Linux) | **32–64 GB** SSD (**40 GB** OK as standard SKU) | 2 cores typical | Container limit **512 MB**; JVM `-Xmx384m` in `docker-compose.edge.yml`. Buffer is **SQLite on disk** (`EDGE_BUFFER_MAX_RECORDS` default 10k). |
| **Multi-edge one host** | Add **~512 MB** per extra edge container | Separate volume paths per `EDGE_SITE_ID` | — | See [PLANT_ONBOARDING_PLAYBOOK.md](PLANT_ONBOARDING_PLAYBOOK.md) §3 matrix. |

Do **not** run Prosys/simulators, heavy tests, or local LLM on the production cloud VM.

## Recommended network model (industry-pragmatic)

**Egress-only plant, hardened cloud broker** — OT never accepts inbound internet for this stack; edge **initiates** outbound TLS to cloud (standard IIoT gateway pattern).

### DNS

| Hostname | Example | Cloudflare |
|----------|---------|------------|
| App / API | `app.yourcompany.com` | Proxied (orange) **if** SSE rules below are satisfied |
| MQTT | `mqtt.yourcompany.com` | **DNS only (grey)** → Hetzner public IPv4 |

MQTT is not HTTP — do not orange-proxy port **8883**.

### Environment (cloud / edge)

- Cloud Caddy: `CADDY_SITE_ADDRESS=app.yourcompany.com`
- `PUBLIC_BASE_URL`, `LOGBOOK_WEBAUTHN_RP_ID`, `LOGBOOK_WEBAUTHN_ALLOWED_ORIGINS` → same HTTPS app origin for **console** WebAuthn (env names are historical; see `.env.example`)
- Edge: `CENTRAL_BASE_URL=https://app.yourcompany.com`, `MQTT_BROKER_URL=ssl://mqtt.yourcompany.com:8883`

### Hetzner firewall (cloud VM)

| Inbound | Source |
|---------|--------|
| 22/tcp | Admin IPs only |
| 80, 443/tcp | Internet (or Cloudflare IP ranges if origin locked) |
| 8883/tcp | **Plant public IPs only** (+ office IP for commissioning) |

Postgres, MinIO, internal Docker ports stay unpublished (compose defaults).

### Plant firewall

| Rule | Action |
|------|--------|
| Outbound 443 | App host |
| Outbound 8883 | MQTT host |
| Inbound from internet | **Deny** |
| LAN | Edge → PLC/OPC ports only |

Prefer **static public IP** on plant uplink; if dynamic IPs, plan **site-to-site VPN** (WireGuard/IPsec) so MQTTS is not open globally.

### TLS & identity

- HTTPS: Caddy ACME on VM (or Cloudflare origin cert — pick one chain).
- MQTT: TLS 1.2+, `allow_anonymous false`, per-site user + ACL (`infra/mosquitto/acl.example`, M4.1).
- Edge config: per-site `EDGE_CONFIG_TOKEN`; MQTT creds from commissioning (`scripts/Commission-Plant.ps1` / onboarding).
- OPC UA production: secured policy + PKI on edge (`OPC_UA_PKI_DIR` / `/pki` volume), not anonymous.

### Cloudflare (if used)

- Bypass cache / long timeouts for `/api/*` and **`/api/stream/*`** (SSE). Caddy uses `flush_interval -1` for streams (`infra/caddy/routes.caddy`).
- Smoke-test Live console before cutover; grey-cloud app is a common fallback if SSE breaks through proxy.
- Central SSE subscriber cap: **32** concurrent connections (`503 STREAM_AT_CAPACITY`).

## Ops checklist (hardware-adjacent)

- [ ] Hetzner **CX23** (or 8 GB tier) + **snapshots**
- [ ] Host cron: `infra/backup/smart-factory-backup.cron` → `scripts/backup-timescaledb.sh`
- [ ] **UPS** + **NTP** on each edge PC
- [ ] One domain; `mqtt` grey-DNS; firewall allowlists
- [ ] Pre-cutover checklist ([PLANT_ONBOARDING_PLAYBOOK.md](PLANT_ONBOARDING_PLAYBOOK.md) §1 or `GET /api/onboarding/checklist`)

## Upgrade path: VPN

Use **plant ↔ Hetzner VPN** when auditors forbid public **8883**, or plants lack static IPs. Bind MQTT to VPN IP; close public 8883. Same application; only networking changes.

## Related files

| Topic | Location |
|-------|----------|
| Cloud compose limits | `docker-compose.cloud.yml` |
| Edge compose limits | `docker-compose.edge.yml` |
| CX23 memory/disk rules | `.cursor/rules/production-constraints.mdc` |
| Telemetry retention (90d) | `central-backend/src/main/resources/db/migration/V11__telemetry_history_lifecycle.sql` |
| Container deploy commands | [README.md](README.md) § Container deploy |