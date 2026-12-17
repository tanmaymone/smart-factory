# System Architecture: Smart Factory & Digital Logbook (Hybrid Edge + Multi-Site Cloud)

> **Purpose of this Document:** This file serves as the single source of truth and architectural blueprint for AI coding assistants (Cursor) and developers building the Smart Factory & Digital Logbook platform. Strictly adhere to the technology choices, safety guardrails, data contracts, and milestone sequencing defined below.

## 1. Executive Summary & Core Philosophy

The platform enables bidirectional communication (read telemetry, execute governed writes/setpoints, store historical analytics, and maintain a digital audit logbook) between industrial PLC/SCADA systems (primarily Siemens S7/OPC UA, plus Modbus TCP and BACnet/IP) and a multi-site cloud control plane.

### Key Architectural Guardrails

1. **Separation of Data Paths (No Direct DB Contention):** SCADA/Edge collectors **never** write directly to the core transactional database. High-frequency telemetry flows through an MQTT ingestion pipeline into a time-series store (TimescaleDB) and an in-memory/Redis latest-value cache.

2. **Governed Write Path (Safety First):** The UI **never** communicates directly with PLCs or edge workers. All write commands pass through the Central Spring Boot Backend for RBAC validation, min/max bounds verification, pluggable interlock evaluation, and immutable audit logging before being dispatched over MQTT to a specific plant edge worker.

3. **Hardware-Level Safety Fallback:** Software interlocks are a mandatory business/safety layer, **not** a substitute for PLC hardwired/ladder logic interlocks.

4. **WAN Resilience (Store-and-Forward):** Plant edge services must buffer telemetry locally (disk/embedded queue) during internet/VPN outages and replay messages in chronological order upon reconnection.

5. **Noise Reduction:** Edge collectors enforce per-tag deadband / Change-of-Value (COV) filtering to prevent network and disk I/O saturation.

### Design Philosophy

**Why this exists:** Decide *what* the system must never break. “Other SCADA products do X” is not enough—need a clear safety or operator reason.

**Ground rules (the guardrails above implement these)**

- **PLC wins on safety.** Cloud/UI checks and logs; never replace ladder or hardwired interlocks.
- **Internet fails.** Edge buffers telemetry and replays in order. Cloud is not required to read the plant.
- **Plant talks to machines; cloud does not.** OPC UA / S7 / Modbus at edge. No PROFINET from the central backend.
- **Data costs RAM, disk, and network.** Use deadband, retention, pagination. Publish only tags that matter.
- **Writes can hurt people or equipment.** One path only: auth → min/max → interlocks → audit → MQTT → ACK. No shortcuts.

**Reject the change if it**

- Skips the single write path, drops audit records, or scrambles offline replay order.
- Adds a service/broker/cache without removing similar complexity or explaining why.
- Adds lots of moving parts (topics, tables, screens) for a small operator job—remove first, tune later.

**Who owns the rule?** Bounds, interlocks, deadband, alarms, and retention need a **named person** (registry/audit), not “company policy.”

**How to build changes:** `.cursor/rules/design-philosophy.mdc` (step order). This section is only the rules above.

## 2. High-Level Topology

```
+-----------------------------------------------------------------------------------+
|                               PLANT SITE (ON-PREMISE EDGE)                        |
|                                                                                   |
|  [Siemens S7 / PLCs / SCADA]                                                      |
|        |  ^                                                                       |
|        |  | (OPC UA / S7 / Modbus TCP / BACnet IP)                                |
|        v  |                                                                       |
|  [Edge Controller Service (Java/Spring Boot or Go)] <---> [Edge Local UI (Web)]   |
|        |  ^                                                                       |
|        |  | (Deadband Filter + Local Disk Store-and-Forward Buffer)               |
|        v  |                                                                       |
|  [Local MQTT Broker (Mosquitto / EMQX)]                                           |
+--------|--------------------------------------------------------------------------+
         |  ^
         |  | (TLS / VPN Bridge: Telemetry Up, Validated Commands Down)
         v  |
+--------|--------------------------------------------------------------------------+
|                               CENTRAL / CLOUD CONTROL PLANE                       |
|                                                                                   |
|  [Cloud MQTT Broker (EMQX / Mosquitto)]                                           |
|        |  ^                                                                       |
|        v  |                                                                       |
|  [Central Backend: Java Spring Boot (Spring Modulith)]                            |
|     |-- Telemetry Ingestor & Alarm Evaluator                                      |
|     |-- Command Validator, Interlock Engine & Audit Logger                        |
|     |-- Tag Registry & Multi-Site Config Manager                                  |
|     |---> [Redis (Hot Latest-Tag Cache)]                                          |
|     |---> [PostgreSQL + TimescaleDB (Hypertables + Relational Core/Audit)]        |
|        |  ^                                                                       |
|        |  | (SSE / WebSockets for Live Stream; REST for Commands & History)       |
|        v  |                                                                       |
|  [Frontend UI: Next.js (App Router, TypeScript)]                                  |
+-----------------------------------------------------------------------------------+

```

### Deploy units

Three images, two machines. Cloud never dials OPC UA / S7 / Modbus. The only cross-site link is MQTT (telemetry + command ACKs up, validated commands down). One edge container per plant (`EDGE_MQTT_CLIENT_ID` unique). Procurement + Hetzner/edge sizing + egress-only network defaults: `PRODUCTION_HARDWARE_AND_NETWORK_PLAYBOOK.md`.

| File | Where | What |
| --- | --- | --- |
| `docker-compose.yml` | dev laptop | TimescaleDB + Mosquitto (MQTTS `:8883`) + MinIO (`127.0.0.1:9000`, `minio-init` bucket). Java + Next on host; `LOGBOOK_OBJECT_ENDPOINT=http://127.0.0.1:9000`. Run `scripts/Generate-DevTls.ps1` before compose up. |
| `docker-compose.cloud.yml` | cloud VM | Infra + `central-backend` + `web-frontend` (internal `:8080`/`:3000`) + **Caddy** (`:80`/`:443`, SSE `flush_interval -1`). Central MQTT `ssl://mosquitto:8883` + `MQTT_USERNAME`/`MQTT_PASSWORD` + `MQTT_CA_CERT_PATH=/certs/ca.crt`. `MQTT_CENTRAL_PASSWORD` required (`:?`). Postgres internal-only; Mosquitto `8883` on VPN bind. |
| `docker-compose.edge.yml` | plant PC | `plant-edge-service` only. `MQTT_BROKER_URL` default `ssl://host.docker.internal:8883`; `MQTT_USERNAME`/`MQTT_PASSWORD` required; optional `MQTT_CA_CERT_PATH` + `CENTRAL_CA_CERT_PATH` (empty = JVM public CA). `CENTRAL_BASE_URL` default `https://host.docker.internal`. Config sync stays HTTP/HTTPS (not MQTT). Diagnostics `127.0.0.1:8081` only — never via Caddy. |
| `docker-compose.dev.yml` | dev laptop | Cloud unit + edge; Caddy `Caddyfile.dev` + dev CA certs; edge `CENTRAL_BASE_URL=https://caddy`, `MQTT_*` dev defaults seeded in `.env` by Generate-DevTls. |

M4.1 (done): Mosquitto `allow_anonymous false`, per-site ACL (`infra/mosquitto/acl.example`), TLS 1.2+ on `8883`. Plaintext `1883` disabled in shipped broker config. Paho v3 clients use `ssl://` (or `tls://` normalized to `ssl://`), username/password, optional PEM CA truststore. Host `mvnw` / anonymous `mosquitto-test.conf` ITs unchanged on `tcp://…:1883` with empty MQTT credentials.

## 3. Industrial Protocol Integration Strategy

The platform categorizes industrial protocols into three integration tiers:

| Tier | Protocol | Integration Strategy | Recommended Library / Driver | 
| ----- | ----- | ----- | ----- | 
| **Tier 1: Native IP (Plug & Play)** | **OPC UA** (Preferred) | Direct Ethernet TCP/IP connection with subscriptions, encryption, and auth. | **Eclipse Milo** (Java) | 
| **Tier 1: Native IP (Plug & Play)** | **Modbus TCP/IP** | Direct Ethernet TCP/IP register read/write over Port `502`. | **Apache PLC4X** or **DigitalPetri Modbus / j2mod** | 
| **Tier 1: Native IP (Plug & Play)** | **Siemens S7 (Ethernet)** | Direct S7comm access over Industrial Ethernet (Port `102`). | **Apache PLC4X** | 
| **Tier 2: IP w/ Protocol Quirks** | **BACnet/IP** | UDP Port `47808` for HVAC/building automation objects. | **BACnet4J** or **Apache PLC4X** | 
| **Tier 2: Bridged Real-Time** | **PROFINET** | **Out of scope for direct JVM polling** due to microsecond determinism & GC pauses. Connect via the Siemens PLC's built-in OPC UA server or S7 interface over the same Ethernet cable. | Eclipse Milo / Apache PLC4X | 
| **Tier 3: Serial / Fieldbus** | **Modbus RTU (RS-485/232), PROFIBUS, BACnet MS/TP** | **Requires client-supplied hardware gateways** (e.g., Moxa/Advantech RTU-to-TCP gateway, Siemens IE/PB Link, Anybus) converting serial signals to Modbus TCP or OPC UA. | Standard Tier 1 drivers talking to Gateway IP | 

## 4. Repository & Application Structure

Structure the workspace as a clean monorepo containing the three deployable applications and shared infrastructure:

```
smart-factory-platform/
├── LOGBOOK_ROUND_PLAYBOOK.md       # M5.8 manual round logbook + SF-M58 sign-off checklist
├── RECIPE_AND_BATCH_AI_PLAYBOOK.md # M6.7 recipe commissioning (SHADOW -> HITL -> AUTO), deadband tuning & SF-M67 sign-off
├── architecture.md                 # This architectural specification
├── docker-compose.yml              # Host-dev infra: TimescaleDB + Mosquitto + MinIO (`127.0.0.1:9000`, `minio-init`)
├── docker-compose.cloud.yml        # Cloud unit: infra + MinIO + central-backend + web-frontend + Caddy
├── docker-compose.edge.yml         # Plant unit: plant-edge-service only (one container per plant)
├── docker-compose.dev.yml          # Laptop: cloud unit + edge; `DEV_DOMAIN`/`sf.local` via Generate-DevTls
├── infra/
│   ├── mosquitto/
│   │   ├── mosquitto.conf          # MQTTS :8883, ACL, password auth (no anonymous 1883)
│   │   └── acl.example             # central-backend + edge-{siteId} + healthcheck users
│   └── caddy/
│       ├── routes.caddy            # Shared /api/* + SSE no-buffer reverse_proxy rules
│       ├── Caddyfile               # Cloud ACME site
│       └── Caddyfile.dev           # Local private-CA :443 (`DEV_DOMAIN`, e.g. sf.local)
├── central-backend/                # App 1: Java 21 + Spring Boot (Control Plane)
│   ├── pom.xml / build.gradle
│   └── src/main/java/com/factory/central/
│       ├── access/                 # Actors, sessions, RBAC (M3.2/M4.2)
│       ├── onboarding/             # Templates, pre-cutover checklist (M3.6)
│       ├── registry/               # Site, Line, TagMapping CRUD & seed data
│       ├── logbook/                # M5 digital logbook (CLOSED): catalog, readings, WebAuthn, evidence, corrections
│       ├── recipe/                 # M6.1-M6.3 CLOSED: process context, recipes/versions, batches, d1/d2 engine, dual-mode rules
│       ├── batchai/                # M6.4-M6.5 CLOSED: golden batch profiling, drift snapshots, LLM client & guardrail pre-filter
│       ├── hmi/                    # M7.1 CLOSED: versioned HMI screens, declarative widget AST, MinIO backgrounds
│       ├── report/                 # M7.2 CLOSED: site branding, area report formats (V24), CSV/XLSX/PDF exports
│       ├── shiftreport/            # M7.3 CLOSED: end-of-shift stakeholder emails (V26), optional LLM + SMTP dispatch
│       ├── ingestion/              # MQTT subscriber, alarm evaluator, Timescale writer
│       ├── cache/                  # Redis / in-memory latest tag state store
│       ├── command/                # RBAC, bounds check, interlock engine, audit log, MQTT publisher
│       └── stream/                 # SSE / WebSocket live push endpoints
├── plant-edge-service/             # App 2: Plant Edge Collector + Thin Edge UI
│   ├── pom.xml / build.gradle      # (Java Spring Boot + Eclipse Milo / PLC4X)
│   └── src/main/
│       ├── java/com/factory/edge/
│       │   ├── driver/             # OPC UA (Milo), S7/Modbus (PLC4X) connectors
│       │   ├── filter/             # Per-tag deadband & Change-of-Value logic
│       │   ├── buffer/             # Persistent disk queue (SQLite/MapDB/RocksDB) for WAN outages
│       │   ├── mqtt/               # Telemetry publisher & command subscriber/ACK publisher
│       │   └── web/                # Local diagnostics REST API & lightweight status UI
│       └── resources/static/       # Thin HTML/JS Edge Diagnostics Dashboard
└── web-frontend/                   # App 3: Next.js (App Router) Multi-Site UI
    ├── package.json
    └── src/
        ├── app/
        │   ├── login/page.tsx      # M4.2 cookie login
        │   ├── (console)/          # SCADA shell (`ConsoleHeader`, `?siteId=&lineId=`)
        │   │   ├── page.tsx        # Live telemetry & alarms
        │   │   ├── registry/       # Tag & connector registry
        │   │   ├── audit/          # Command audit logbook
        │   │   ├── onboarding/     # M3.5 wizard
        │   │   ├── logbook/        # catalog, qr, field-access, monitor, export, approvals, assignments, audit, timeline
        │   │   ├── recipes/        # M6.6 process context, versioned recipes, d1/d2 rule builder & admin approval
        │   │   └── batches/        # M6.6 active batch cockpit, d1/d2 strip, auto kill-switch, proposals & AI drawer
        │   └── (field)/            # Mobile round UI (no console chrome)
        │       ├── layout.tsx      # `FieldLogbookLayout`
        │       └── round/          # page.tsx, sign-in/page.tsx, scan/[token]/page.tsx
        ├── components/
        │   ├── field/              # QR grant, Enter/History/Trends tabs, WebAuthn step-up
        │   ├── logbook/            # Console monitor, export, approvals
        │   ├── recipe/             # Process profile/tag semantics forms, rule AST builder, deadband warnings
        │   └── batch/              # Phase stepper, golden envelope chart, kill switches, proposals & AI assistant drawer
        └── hooks/
            └── useTelemetryStream.ts # SSE client hook with auto-reconnect

```

## 5. Technology Stack Breakdown

### 5.1 Central Control Plane (`central-backend`)

* **Language & Framework:** Java 21, Spring Boot 3.x (structured cleanly using **Spring Modulith** domain boundaries).

* **Persistence:**

  * **PostgreSQL 16 + TimescaleDB Extension:** Relational tables for `sites`, `lines`, `tag_mappings`, `alarms`, and `command_audit_logs`. TimescaleDB hypertables (with compression and retention policies) for `telemetry_history`.

  * **Redis (or Caffeine in-memory fallback for local single-node dev):** Sub-millisecond reads for current/latest tag values and active alarm states.

* **Messaging & Streaming:**

  * **Eclipse Paho MQTT v3 (`org.eclipse.paho.client.mqttv3` 1.2.5) + Spring Integration MQTT:** Connects at startup (QoS 1). Sole inbound callback: `MqttInboundRouter` (`subscribeWithResponse`, SUBACK `0x80` logged). `app.mqtt.username`/`password`, `app.mqtt.tls.ca-cert-path`, hostname verify on `ssl://`. Broker-down at startup does not fail Spring; MQTT publish failure still `FAILED_EDGE`. Not MQTT v5.

  * **Spring WebMVC `SseEmitter` (or WebSockets):** Pushes real-time tag changes, alarm transitions, and command ACK updates to Next.js clients.

### 5.2 Plant Edge Service (`plant-edge-service`)

* **Language & Framework:** Java 21 + Spring Boot (leveraging **Eclipse Milo** for OPC UA and **Apache PLC4X** for S7/Modbus TCP) *or* Go for ultra-lightweight edge footprints. *(Note: Standardizing on Java 21 + Spring Boot for both Central and Edge allows sharing DTOs, validation logic, and unified team tooling).*

* **M2.1 OPC UA Probe (done):** Non-web Boot app; Milo `1.1.8`; endpoint `${OPC_UA_ENDPOINT:${OPC_ENDPOINT_URL:opc.tcp://localhost:53530/OPCUA/SimulationServer}}`; discovery+`EndpointUtil.updateUrl` host/port rewrite; `app.opcua.security.*` selects endpoint (`None`+`anonymous` local/dev; `Basic256Sha256` SignAndEncrypt + `pki-dir` for secured servers — missing trust = `IllegalStateException` fail-fast, not BACKOFF); 5s timeout; seven seed tags use `nsu=http://www.prosysopc.com/OPCUA/SimulationNodes/;i=…` (INDORE LINE-01×3, INDORE LINE-02 VALVE_201_POS, PUNE LINE-01×3); `MiloOpcUaSession.start` syntax-checks addresses, connects, reads `Server_NamespaceArray`, resolves URI→index (no non-zero `ns=` in YAML/seeds); initial READ then CHANGE subscription; log `OPC event=READ|CHANGE … quality=…`; `QualityGate` for trust; fail-fast empty/invalid NodeId/Bad initial read/Bad monitored-item; unreachable server (`OpcUaUnavailableException`) soft-starts into BACKOFF. Tests `EDGE-NS` / `EDGE-QUALITY` / `EDGE-TYPE` / `EDGE-RECONNECT` / `EDGE-SEC`. Mid-run loss reconnect is M2.2.

* **M2.2 Deadband + Disk Buffer (done):** `DeadbandFilter` keyed `siteId|lineId|tagCode`; per-tag `deadband` in yaml (valves 0.5, TEMP_C 0.2, TEMP_SP 0.1); same-kind numeric compare via `BigDecimal.valueOf`; bool/string COV; NaN/Inf never become lastGood; BAD repeat held; UNCERTAIN deadbands vs last uncertain emit; GOOD return uses lastGood baseline; only `QualityGate.requireGood` + finite updates lastGood. `StoreAndForwardQueue` SQLite WAL (`app.buffer.path`, max 10000, drop-oldest + warn); publish outside lock; `inflightSeq`-safe eviction; `TelemetryLink` port. Mid-run OPC UA loss → `session.close` then `start` (namespace re-resolve + subscription recreate); generation-guarded backoff (`reconnect-initial-ms`/`max-ms`); filter+queue survive; startup unreachable server uses the same BACKOFF path (config/PKI errors still fail-fast).

* **M2.3 MQTT Telemetry Publisher (done):** Paho `1.2.5` `MqttTelemetryLink` → `site/{siteId}/line/{lineId}/telemetry` QoS 1; Section 7.1 envelope + reading `nodeId`; memory persistence + `cleanSession`; delete SQLite row only after sync publish; `connectComplete`/`bindRecovery` → `onLinkRecovered`. `PacedOutboundDrainer` (`edge-buffer-drain`, `drain-batch-size`/`drain-pause-ms`); fast-path claims head seq under lock (no race with worker); open logs `residualDepth`; local `EdgeLinkHealth` (`CONNECTED`|`DISCONNECTED`, `bufferedCount`, `lastPublishAt`). Broker-down at startup does not fail OPC UA. Tests `EDGE-MQTT` / `EDGE-BUFFER`.

* **M2.4 Command Subscriber + OPC Write + ACK (done):** Second Paho client `${EDGE_MQTT_CLIENT_ID:plant-edge}-commands` (memory + `cleanSession=true` — no broker offline queue; re-subscribe `site/+/line/+/commands` on connect/`connectComplete`); single `edge-command` worker + capacity-32 queue; yaml allow-list resolve (`externalAddress`/`nodeId`/tagCode` as `nsu=` strings); `CommandWriter`/`OpcUaCommandWriter` via live `MiloOpcUaSession.resolve` + write+readback; `QualityGate` on DataType attr / write status / readback (Uncertain ≠ ACK); terminal `ACKED` readback fans into shared `ReadingPipeline` as `TagReading.EVENT_COMMAND` (same deadband, `TagObservationStore`, and MQTT telemetry path as subscription samples — covers servers that omit client-write DataChange notifications); tests `EDGE-CMD-READBACK`; `CommandValueCoercer` only Variant builder (Float→`float` finite, UInt16→`UShort` 0..65535); ACK → `site/{siteId}/line/{lineId}/commands/acks` with dual aliases `appliedValue`/`observedValue` + `errorMessage`/`reason` (explicit JSON nulls); edge status `REJECTED` → central `FAILED_EDGE`; terminal ACK replay vs transient retry (`queue full` / session unavailable); `EdgeCommandHistory` cap 32. Writable seed tags share Prosys Constant Double `nsu=…;i=1007` (Counter `i=1001` Int32 read-only, `i=1002`–`i=1006` read-only generators). `REACTOR_TEMP_C` stays Random `nsu=…;i=1002`. Telemetry may include `nodeWritable`. Latest cache stores `observedDataType` + `nodeWritable`. `POST /api/commands` rejects `NODE_TYPE_MISMATCH` / `NODE_NOT_WRITABLE` (422, `REJECTED_VALIDATION`) when those facts are already known. Tests `EDGE-CMD` / `EDGE-TYPE` / `GW-NODE`.

* **Local Resilience:** SQLite WAL outbound queue buffers filtered `TelemetryRecord`s when `TelemetryLink` is down; paced FIFO drain on recover; reopen logs residual depth and replays undeleted rows.

* **M3.3 Edge Onboarding Probe (done):** Edge dials; Central only forwards. Edge `POST /api/onboarding/probe` on loopback `:8081` (same trust as `GET /api/edge/status`). Central registers `AccessAction.ONBOARDING_PROBE` (admin only), same gates, then posts the validated `byte[]` to `${EDGE_BASE_URL:http://127.0.0.1:8081}` (one local edge for this onboarding path, not multi-site routing; 15s RestClient; copy 200/409/422 only when `Content-Type` is `application/json`, else 502 `EDGE_BAD_RESPONSE`; 503 `EDGE_UNREACHABLE` only when no HTTP response). Both controllers take `HttpServletRequest` (no `@RequestBody`). Gate order (later gates do not run): auth on Central only (401/403 `FORBIDDEN`) → flag `app.onboarding.probe-enabled` (default **false**; 403 `PROBE_DISABLED`, stream unread) → 413 `BODY_TOO_LARGE` (32 KiB) → 400 `{"code":"INVALID_REQUEST_BODY","message":"probe body is invalid"}` from a probe-only `ObjectMapper.copy()` whose `CoercionConfig` fails Integer/Float/Boolean into `LogicalType.Textual` (not an `ObjectMapper` bean); root JSON `null` is the same 400 (`readValue` returns Java null and does not throw) → 422 `ENDPOINT_URL_INVALID`|`SECURITY_MODE_UNSUPPORTED`|`NODE_IDS_LIMIT_EXCEEDED`|`NODE_ID_TOO_LONG` (full `fieldErrors` in that order; `securityMode` exact `None`|`SignAndEncrypt`; `Sign` waits for M4.3) → edge `tryLock` (409) / Central forward of the same `byte[]`. Raw-authority URL parse (opaque/empty authority/userinfo/query/fragment rejected, bare "?" and "#" included, %3F and %23 kept on the path; `_` hosts kept; bracket interior `[0-9A-Fa-f:.]+`; host ≤253; bracket remainder after `]` is empty or `:` + port (`[::1]4840` rejected); port `[0-9]{1,5}` no leading zero then `1..65535`; omitted port 4840; dial URL `opc.tcp://host:port` + `rawPath` or `""`). Edge: 8s deadline after `tryLock`; SignAndEncrypt `pki-dir` before DNS; resolve on fixed 2-thread `opcua-probe-io` (`SynchronousQueue`/abort → `probe I/O pool saturated`); bounded `Socket.connect` on the probe thread before `DiscoveryClient.getEndpoints(canonical).get()`+rewrite on that same pool; `createForProbe` (request mode, Anonymous); one value `readValues` + one DataType `read`; `disconnect().get(2s)` only (no `Stack.releaseSharedResources()`). Envelope qualities `GOOD`|`BAD`|`UNREACHABLE`; empty `nodeIds` is M3.5 Step 2 (`error` null ⇒ namespace table read); M3.5 Step 3 chunks at 32. Shared fixture `contracts/onboarding-probe-validation.json`. Tests `EDGE-PROBE`; sign-off tag `EDGE-PROBE-M33` (combined Prosys `i=1001`/`i=1002`/`i=999999`; Assumptions-skip when 53530 is down does not close the milestone).

* **M3.4 Registry→Edge Config Sync + OPC Hot-Reload (done):** One site per edge process (`app.edge.site-id` / `EDGE_SITE_ID`, `^[A-Za-z0-9][A-Za-z0-9_-]{0,63}$`; `getNormalizedSiteId()` trims on read). `app.edge.config-sync-enabled` defaults **true** and `app.opcua.tags` is **gone from the main yaml** — central is the single source. Static fallback = `EDGE_CONFIG_SYNC_ENABLED=false` **plus** an explicit tag list (test fixture `application-static-tags.yml`, profile `static-tags`, used by `SeedAlignmentTest`); with sync on and no tags the probe no longer fails fast, it idles. `EdgeConfigSync` (`edge-config-sync` daemon, `ApplicationReadyEvent`, `config-poll-ms` 15s / `config-timeout-ms` 5s) does conditional `GET /api/edge/{siteId}/config` (`If-None-Match: "v{version}"`) and owns `EdgeSyncView` only (`NONE`|`CENTRAL`|`LOCAL_SNAPSHOT`|`STATIC_YAML`); bootstrap reconciles the last-known-good snapshot first, then polls. `EdgeConfigSnapshotStore` = atomic `.tmp` + `ATOMIC_MOVE` envelope `{schemaVersion,siteId,savedAt,sha256,manifestJson}`; checksum/parse failure → `.bad` quarantine + treated absent; foreign `siteId` ignored in place. Accepted manifest bodies need matching `siteId`, `version >= 1`, non-blank `contentHash`, array `lines`. `EdgeConfigClient` needs `@Autowired` on its single-arg ctor (the RestClient ctor is test-only).
  * **Reconcile (all on the single `opcua-reconnect` thread via `EdgeConfigReconcileHook` → `OpcUaProbe.requestReconcile` → `OpcUaReconciler`):** `DesiredTagClassifier` runs first with no I/O — rejects `unsupported protocol` / `missing siteId/lineId/tagCode` / `deadband must be >= 0` / `invalid node id syntax` / `duplicate site/line/tagCode`. Phase branches: **empty accepted** → clear catalog, empty `ConfiguredTagIndex`, clear store + filter, `activeTagCount=0`; UP → intentional close → IDLE, BACKOFF → cancel timer → IDLE (never schedules). **non-empty + BACKOFF** → no-op (the scheduled attempt owns it). **non-empty + IDLE** → `session.startLenient`; `OpcUaUnavailableException` → BACKOFF + schedule (delay doubles only on a reconnect pass). **non-empty + UP** → identity diff on tagKey→`externalAddress`: unchanged ⇒ deadband/writable only, no subscription work (baselines survive); changed ⇒ `prepareSwap` (one NamespaceArray refresh per pass, initial READ only for new/re-addressed keys, buffered) → empty accepted ⇒ `abortSwap` + IDLE path → else `deactivateReadings` (old listeners go no-op through a token gate) → publish catalog → `prune`/`evict` (DeadbandFilter UNSEEDED for new/address-changed/removed) → `commitSwap` (flush buffered READs → `setPublishingMode(true)` → delete old) → replace `ConfiguredTagIndex` + `EdgeApplyView`. `contentHash` short-circuit only when phase is UP **and** `appliedRejectedCount == 0`. `onSessionLost`: intentional close or empty desired → IDLE with no backoff. Subscription requests lifetime 1200 (~10 min at 500ms). Every 10s while UP, if a tag's last notification is ≥12s old and a Read value differs, treat that as session loss and reconnect — the session can stay UP after the server drops the subscription.
  * **Lenient OPC UA:** `MiloOpcUaSession.startLenient` / `prepareSwap` / `deactivateReadings` / `commitSwap` / `abortSwap` + `OpcUaApply.{Reject,Result}`. `NamespaceResolver` holds strict `parseAll`/`resolveAll` and lenient `resolveLenient` (`unknown namespace uri`); `LenientTags` holds per-tag `bad initial read` plus a parked subscription (`SubscriptionLifetime.configure` → `create()` → `setPublishingMode(false)` → `createMonitoredItems()` → per-item `bad monitored item create`). Watchdog, bad status, and transfer failure call the same session-lost path. Strict `start()` (static mode) is unchanged and still fail-fast. Connection failure always throws; only per-tag faults become rejects.
  * **Phase `IDLE`** is first-class: `isRunning()` is `phase != STOPPED` so MQTT, commands, and diagnostics stay up while the edge is intentionally connected to nothing; `OpcUaLinkHealth.markIdle` → `DISCONNECTED`/`IDLE` with `lastError` cleared (M4.4 heartbeat must not flag it offline or stale).
  * **MQTT site scope:** `MqttCommandClient` takes the filter string; sync on ⇒ `site/{siteId}/line/+/commands` (the `site/+/...` wildcard survives only in static mode). `CommandDispatcher` holds an `AtomicReference<ConfiguredTagIndex>` (`replaceConfiguredTags`), silently drops cross-site topics with no ACK when sync is on, and rejects `tag is not writable`.
  * **Status/UI:** `GET /api/edge/status` gains `config` (`EdgeSyncView` + `EdgeApplyState`/`EdgeApplyView`: `syncEnabled`, `siteId`, `source`, fetched/applied version + hash, `lastSyncedAt`/`lastAttemptAt`/`lastError`/`lastAppliedAt`, `activeTagCount`, `rejectedCount`, `rejected[{lineId,tagCode,externalAddress,reason}]`); `tags[]` come from `ActiveTagCatalog` (LinkedHashMap = manifest order) when sync is on or the catalog is non-empty, else yaml, and now carry `writable`. `TagObservationStore` gates `record` on the catalog once published and `prune`s to allowed keys under a leaf lock. Static page adds the config card, a writable column, and a muted `IDLE` pill (no "server not live" banner while IDLE). Compose: `EDGE_CONFIG_SYNC_ENABLED`/`EDGE_SITE_ID`/`CENTRAL_BASE_URL`/`EDGE_CONFIG_SNAPSHOT_PATH=/data/edge-config.json` on `docker-compose.edge.yml`; dev overrides `CENTRAL_BASE_URL=http://central-backend:8080`. Tests `EDGE-CONFIG`.

* **M2.5 Edge Device UI (done):** Servlet on `127.0.0.1:8081` (Tomcat max 8; central stays `8080`); `GET /api/edge/status` aggregates `OpcUaLinkHealth` + `TagObservationStore` (record every reading w/ `emitted` incl. deadband holds) + `MqttTelemetryLink.health()` + cmd `isConnected()` (cleared on `connectionLost`, not `messageArrived`) + `EdgeCommandHistory` (32); static poll page keeps last-good render on failed poll. Tests `EDGE-UI`.

* **M4.3 OPC UA Security & Trust Store (done):** `app.opcua.security.*` ← `OPC_UA_SECURITY_POLICY` (`None`|`Basic256Sha256`|`Aes128_Sha256_RsaOaep`|`Aes256_Sha256_RsaPss`|`Basic256`; rejects `Basic128Rsa15`), `OPC_UA_SECURITY_MODE` (`None`|`Sign`|`SignAndEncrypt`; blank ⇒ `None` when policy `None` else `SignAndEncrypt`), `OPC_UA_IDENTITY` (`anonymous`|`username`|`x509`; non-anonymous requires secured policy), `OPC_UA_PKI_DIR` + optional `OPC_UA_APPLICATION_URI` / username password **or** `password-file` / `user-cert-path`+`user-key-path` / `OPC_UA_MAX_REJECTED_CERTS` (edge-only — never in Central DB, config manifest, or status). Milo `FileBasedTrustListManager` + `FileBasedCertificateQuarantine` under `pki-dir/{own,trusted/{certs,crl},issuer/{certs,crl},rejected}`; empty `trusted/certs` allowed on commissioning (untrusted server → `rejected/*.der`, no fallback to `None`). `OpcUaClientFactory` picks policy/mode/user token; `Sign` + `username` rejects `UserTokenPolicy` with `SecurityPolicy#None` (`POLICY_MISMATCH`). `OpcUaProbe.Phase.SECURITY_REJECTED` on `OpcUaSecurityException` (config-sync reconcile no-op while rejected; digest watch on `trusted/certs/` + `requestSecurityRetry()` / `POST /api/edge/opcua/reconnect` w/ `X-Edge-Local-Action: 1`). Local-only `EdgeSecurityController` (`GET /api/edge/security/trust-store`, promote/dismiss rejected → `trusted/certs/` atomically). Status exposes `securityErrorCode` + trust counts; onboarding probe accepts `Sign`|`SignAndEncrypt`, returns `errorCode`/`security` diagnostics (`SERVER_CERT_UNTRUSTED`, `PKI_CONFIG_INVALID`, …). Compose: optional `OPC_UA_*` env + `${OPC_UA_PKI_HOST_DIR:-./infra/opcua-pki}:/pki:rw`; dev defaults unchanged (`None`+`anonymous`). Helper `scripts/Generate-OpcUaClientPki.ps1`. Tests `EDGE-SEC-M43-*` / `EDGE-PROBE-M43-04`.

### 5.3 Multi-Site Web Frontend (`web-frontend`)

* **Framework:** Next.js App Router, TypeScript, Tailwind v4, shadcn/ui (dark-slate SCADA shell).

* **Communication:** Native `EventSource` (SSE) for real-time telemetry/alarm/ACK streams; standard `fetch` REST calls for historical charts, tag configuration, and governed write requests.

* **M1.7/M1.8 Live Console:** Query-string site/line (`?siteId=&lineId=`); URL sync picks first non-`ARCHIVED` catalog pair when params missing/invalid; `/onboarding` with no `siteId`/`lineId` stays unscoped (step 1 register — no session restore) even when the catalog is non-empty; other consoles still default the first pair; generation-scoped REST snapshot (`/api/telemetry/latest` + `/alarms`) plus same-origin fetch SSE (`/api/stream/telemetry` → backend; `TAG_UPDATE`/`ALARM_EVENT`/`COMMAND_UPDATE`/`CRITICAL_WRITE_UPDATE`); full `TagMapping` join for write affordances; connection pill includes `at-capacity`. **Dev rewrites** (`next.config.ts` → `BACKEND_ORIGIN`): `/api/telemetry/:path*`, `/api/registry/:path*`, `/api/onboarding/:path*`, `/api/access/:path*`, `/api/auth/:path*`, `/api/stream/:path*`, `/api/commands` + `/api/commands/:path*`, `/api/logbook/:path*`, `/api/report/:path*`, `/api/recipes/:path*`, `/api/batches/:path*`, `/api/batch-ai/:path*`, `/api/hmi/:path*`, `/api/shift-reports/:path*`. **Dual layouts:** `(console)/*` keeps `ConsoleHeader` + sidebar; `(field)/round/*` uses `FieldLogbookLayout` only (no Live/Registry/Audit chrome). **Shell nav:** Operations (Live, Audit, Round logbook → `/logbook/monitor?siteId=&lineId=`, **Batches** → `/batches?siteId=&lineId=`) + Configuration (Registry, **Access** → `/access?siteId=&lineId=` `ONBOARDING_ADMIN` nav hide, Onboarding, **Recipes** → `/recipes?siteId=&lineId=`); slim top bar = site/line + stream pill + user; `?siteId=&lineId=` preserved on nav links; `(field)/round/*` remains completely isolated. **SSE reuse (M6):** Batch phase transitions, live $d_1$/$d_2$ summaries, pending rule proposals, auto kill-switch trips, and AI suggestion updates stream over the existing `/api/stream/telemetry` session as `BATCH_EVENT` (no second `EventSource` per tab).

## 6. Data Models & Database Schema

### 6.1 Core Relational Tables (PostgreSQL)

1. **`sites`** (Flyway V1 + `V5__registry_lifecycle.sql`):

   * `id` (String PK / `siteCode`, e.g., `INDORE`, `PUNE`)

   * `name` (VARCHAR)

   * `timezone` (VARCHAR)

   * `status` (ENUM: `ONLINE`, `DEGRADED`, `OFFLINE` — connectivity)

   * `lifecycle` (ENUM: `DRAFT`, `VERIFIED`, `ACTIVE`, `ARCHIVED`; V5 default `ACTIVE` for seed; API create default `DRAFT`)

   * `site_label` / `line_label` (V8, UI-only words per site; default `Site`/`Line`; optional on POST; PUT may change them alone — no `site_config_revisions` bump; omitted on PUT keeps stored; not in edge manifest/`contentHash`)

   * REST: `GET/POST /api/registry/sites`; `GET/PUT /api/registry/sites/{siteCode}` (POST idempotent on `siteCode`: 201 create / 200 existing); `POST /api/registry/sites/{siteCode}/delete-preview` (`REGISTRY_WRITE`); `DELETE /api/registry/sites/{siteCode}` (204 DRAFT-only hard delete, revokes active edge tokens, cascades lines/tags; keeps `telemetry_history` + `command_audit_logs`; 409 `REGISTRY_NOT_DRAFT` | `EDGE_ONLINE` | `LOGBOOK_HISTORY_EXISTS`)

2. **`lines`**:

   * PK `(site_id, id)` — `id` / `lineCode` e.g. `LINE-01` (Java property `lineId`); same line code allowed per site

   * `site_id` (FK -> `sites.id`)

   * `name` (VARCHAR)

   * `lifecycle` (`DRAFT` / `VERIFIED` / `ACTIVE` / `ARCHIVED`; V5)

   * REST: `GET/POST /api/registry/lines`; `GET/PUT /api/registry/lines/{siteCode}/{lineCode}` (POST idempotent on `(siteCode,lineCode)`); `POST .../delete-preview`; `DELETE ...` (204, DRAFT-only; same guards as site delete)

   * `POST /api/registry/demo/clear` (`REGISTRY_WRITE`): removes seed `INDORE`/`PUNE` even when `ACTIVE`; still blocks on `EDGE_ONLINE`; idempotent when absent

   * Hard-delete guard: `LogbookRetentionGuard.readingCount` (M5 replaces `LogbookRetentionGuardNoOp` when `logbook_reading` exists)

3. **`tag_mappings`** (Flyway `V1__registry.sql` + `V2__tag_alarm_thresholds.sql` + V5; unique `(site_id, line_id, tag_code)`):

   * `id` (UUID PK)

   * `site_id` (FK -> `sites.id`)

   * `line_id` (with `site_id` FK -> `lines(site_id, id)`)

   * `tag_code` (VARCHAR, unique per site+line, e.g., `VALVE_101_POS`, `REACTOR_TEMP_C`)

   * `description` (VARCHAR)

   * `protocol` (ENUM: `OPC_UA`, `S7`, `MODBUS_TCP`, `BACNET_IP`)

   * `endpoint_url` (VARCHAR; default seed `opc.tcp://localhost:53530/OPCUA/SimulationServer`, override `OPC_ENDPOINT_URL`)

   * `external_address` (VARCHAR, e.g., `nsu=http://www.prosysopc.com/OPCUA/SimulationNodes/;i=1007` or `DB1.DBD0`)

   * `data_type` (ENUM: `FLOAT`, `INT`, `BOOLEAN`, `STRING`)

   * `unit` (VARCHAR, e.g., `%`, `°C`, `bar`)

   * `writable` (BOOLEAN, default `false`)

   * `min_value` (DOUBLE PRECISION, nullable — enforced on writes)

   * `max_value` (DOUBLE PRECISION, nullable — enforced on writes)

   * `deadband` (DOUBLE PRECISION, default `0.0` — minimum delta required to publish telemetry)

   * `warning_low` / `warning_high` (DOUBLE PRECISION, nullable)

   * `critical_low` / `critical_high` (DOUBLE PRECISION, nullable; V2 migrated from `alarm_low`/`alarm_high`)

   * `interlock_rule_key` (VARCHAR, nullable — references pluggable backend safety rule)

   * `critical` (BOOLEAN NOT NULL default false; Flyway `V22__critical_tag_write_approval.sql` — human approval gate for `POST /api/commands`; **omitted from edge manifest**; critical-only registry PUT does not bump `site_config_revisions`)

   * `lifecycle` (`DRAFT` / `VERIFIED` / `ACTIVE`; V5). Live only when site+line+tag all `ACTIVE` (`RegistryLiveness` / `RegistryLivenessService` single gate: ingest, commands `TAG_NOT_ACTIVE`, latest/alarms/SSE `filterLive`). Site/line demotion uses `evictScope` (O(cached), no per-tag DB). Tag/batch demotion uses `reconcileCache`/`removeCacheEntry`. Batch may set `ACTIVE` when parents are live but never seeds latest-cache — next ingest sample fills it.

   * REST: `GET /api/registry/tags?siteId&lineId&protocol&writable`; `POST /api/registry/tags` (201, default lifecycle `ACTIVE`); `PUT /api/registry/tags/{id}` (siteId/lineId immutable); `DELETE /api/registry/tags/{id}` (204, missing → `TAG_NOT_FOUND`, evicts latest-cache; `telemetry_history` + `command_audit_logs` kept); `POST /api/registry/tags/batch` JSON/CSV upsert (200 row summary; batch default lifecycle `DRAFT`; strict `minValue < maxValue`); errors `{code,message,fieldErrors}`

4. **`command_audit_logs` (Immutable Append-Only)**:

   * `command_id` (UUID PK)

   * `site_id` (VARCHAR)

   * `line_id` (VARCHAR)

   * `tag_code` (VARCHAR)

   * `requested_value` (VARCHAR)

   * `previous_value` (VARCHAR, nullable)

   * `requested_by` (VARCHAR — server-derived actor id from `ActorContext`; body `requestedBy` ignored)

   * `reason` (TEXT — mandatory operator note for digital logbook)

   * `status` (ENUM: `VALIDATED_DISPATCHED`, `REJECTED_VALIDATION`, `REJECTED_INTERLOCK`, `ACKED`, `FAILED_EDGE`, `TIMEOUT`)

   * `rejection_reason` (TEXT, nullable)

   * `applied_value` (VARCHAR, nullable — from edge ACK)

   * `created_at` (TIMESTAMPTZ)

   * `acked_at` (TIMESTAMPTZ, nullable)

   * Flyway `V4__command_audit_logs.sql`; identity columns insert-only (trigger); ACK/publish-failure transition only via `UPDATE ... WHERE status='VALIDATED_DISPATCHED'` → `ACKED`|`FAILED_EDGE`; SSE `COMMAND_UPDATE` only when update count=1. Edge ACK status `REJECTED` stored as `FAILED_EDGE`. MQTT publish failure → same conditional `FAILED_EDGE` + `rejection_reason` `MQTT publish failed: …` + SSE when transitioned. REST: `POST /api/commands` (202 `VALIDATED_DISPATCHED` | `PENDING_APPROVAL` on `tag_mappings.critical` / 409 `APPROVAL_ALREADY_PENDING` / 422 / 503; gated `OPERATOR`|`SUPERVISOR`); `GET /api/commands/audit` → paginated `{items,page,size,totalElements,totalPages}`; query `siteId|lineId|tagCode|status|requestedBy|createdFrom|createdTo|page|size` (`requestedBy` substring; ISO instants); no update/delete endpoints. MQTT `issuedBy` = same actor id as `requested_by`. Flyway `V17` adds nullable insert-only provenance columns (`origin_type` NOT NULL default `'OPERATOR'`, `batch_run_id`, `recipe_rule_id`, `proposal_id`, `ai_suggestion_id`) and extends the immutability trigger so provenance fields cannot be altered after insert. **Critical writes (V22):** `critical_write_request` stages pending human approval (no MQTT/audit until approve); `GET /api/commands/approvals`, `GET /api/commands/approvals/{id}`, `POST .../approve` (`CRITICAL_WRITE_APPROVE`: `SUPERVISOR`|`ONBOARDING_ADMIN`, maker-checker), `POST .../reject`; audit insert **before** CAS `UPDATE` on approve; SSE `CRITICAL_WRITE_UPDATE` after commit and **before** MQTT on approve; lazy + sweeper `EXPIRED`. `AUTO_COMMAND` → `CRITICAL_TAG_AUTO_FORBIDDEN` (no audit/MQTT); `recipe_rule_execution_log.outcome` `BLOCKED_CRITICAL_TAG`.

5. **Digital logbook (M5.1–M5.9, Flyway `V12`–`V20`):** **V12** `logbook_area` / `logbook_equipment` (`qr_token` UUID, natural upsert `(site_id,line_id,business_id)`, FK → `lines`) / `logbook_parameter` (`linked_tag_id` → `tag_mappings` ON DELETE SET NULL, `discrepancy_delta`); `actor_webauthn_credentials` + `actor_face_reference` + `logbook_credential_enrollment_tokens` (hashed single-use). **V13** `logbook_reading` + append-only `logbook_reading_correction` (no FK to reading); transaction-local trigger `stationshift.reading_correction` gates UPDATE/DELETE; `LogbookReadingRetentionGuard`. **V14** `logbook_correction_request`, `logbook_operator_supervisor`, `logbook_audit_events`. **V20 (M5.9 ad-hoc parameters):** nullable `parameter_id`; `adhoc_name`/`adhoc_unit`; generated `parameter_identity TEXT NOT NULL` (`parameter_id::text`); unique `(idempotency_key, parameter_identity)`; correction snapshots `adhoc_*`; `IS DISTINCT FROM` immutability on frozen columns. History/monitor/timeline/export/count include unregistered rows; no SCADA discrepancy; `GET /readings/series` + `LogbookReadingWindowPort` stay catalog-only. Tests `SF-M59`. UUIDv7 PKs via Java `uuid-creator`. Round readings never land in `telemetry_history`. REST `/api/logbook/**`; tests `SF-M51`..`SF-M58`.

6. **`actors`** + **`auth_sessions`** + **`edge_site_credentials`** (Flyway `V6` + `V9` + **`V25` console biometric**): BCrypt `password_hash`, `enabled`, `bootstrap` (seed `APP_ADMIN_USERNAME` only), roles incl. `ONBOARDING_ADMIN`. Human auth: `POST /api/auth/login` (password; `PASSWORD_LOGIN_DISABLED` when enrolled biometrics unless `bootstrap`/`VIEWER`) → `SF_SESSION` HttpOnly cookie; console WebAuthn/face `POST /api/auth/login/methods`, `/webauthn/*`, `/face/*`, `/enroll/*` (`OPEN`, `auth_sessions.login_method` `PASSWORD|WEBAUTHN|FACE`). Shared credentials in `access.biometric` (V12 tables unchanged): WebAuthn verifiers, `BiometricChallengeStore`, face refs in MinIO (`app.auth.biometric-object` = `LOGBOOK_OBJECT_*`), optional `AUTH_FACE_VERIFY_URL` DeepInfra match. Admin lifecycle `POST|GET|DELETE /api/access/actors/{actorId}/biometric/**`; field routes delegate (`/api/logbook/field/auth/*`, retained admin enrollment-token). Audit `field_credential` via `BiometricCredentialAuditEvent` → logbook listener. Headless edge: `Authorization: Bearer sf_edge_*` in `edge_site_credentials`. REST: `GET|POST /api/access/actors`, `GET|POST /api/access/edge-credentials`, `DELETE /api/access/edge-credentials/{id}` (`ONBOARDING_ADMIN` only). `SecurityContextActorResolver` + `AccessInterceptor`/`AccessPolicy` sole RBAC; legacy `X-Setup-Token`/`X-Actor-Id` ignored (401). `GET|HEAD /api/edge/{siteId}/config` → `EDGE_CONFIG_READ` (edge token site-bound only). Next.js same-origin cookie; no client bootstrap token. Shared-tablet WebAuthn cannot prove individual attribution (caveat unchanged).

7. **Process Context, Recipes, Batches & Rule Execution (M6.1–M6.3, Flyway `V15`–`V17`, UUIDv7 PKs):**
   * **V15 (Process Context & Recipe/Batch Core):**
     * `line_process_profile`: PK `(site_id, line_id)` FK → `lines`, `process_type`, `unit_operations`, `utilities_summary`, `vessel_constraints`, `safety_notes`, `owner_actor_id`, `updated_at`.
     * `tag_process_semantics`: PK `tag_id` FK → `tag_mappings(id) ON DELETE CASCADE`, optional `equipment_id` FK → `logbook_equipment(id) ON DELETE SET NULL` (validated to same `(site_id, line_id)`), `equipment_label`, `signal_role` (`PV`|`MV`|`SP`|`DISTURBANCE`|`UTILITY`), `control_effects_jsonb` (`[{targetTagCode, direction: DIRECT|INVERSE, deadTimeSec, gainNote}]`), `operating_notes`, `owner_actor_id`, `updated_at`.
     * `recipe`: `(id, site_id, line_id, code, name, description, owner_actor_id, created_at)` — composite FK → `lines`, unique `(site_id, line_id, code)`.
     * `recipe_version`: `(id, recipe_id, version_number, status DRAFT|APPROVED|ARCHIVED, product_family, cqa_jsonb, failure_modes_jsonb, config_hash, created_by, approved_by, approved_at)` — `APPROVED` immutable; DB `CHECK (approved_by IS NULL OR approved_by <> created_by)`.
     * `recipe_phase`: `(id, recipe_version_id, sequence_order, phase_code, name, phase_objective, entry_criteria, exit_criteria, target_duration_sec, max_duration_sec, target_setpoints_jsonb, allowed_manipulated_tags TEXT[])`.
     * `batch_run`: `(id, site_id, line_id, recipe_version_id, batch_code, status PLANNED|RUNNING|PAUSED|COMPLETED|ABORTED, current_phase_id, auto_command_enabled BOOLEAN DEFAULT false, batch_context_jsonb, started_by, started_at, ended_at, outcome_grade, notes)` — partial unique index on `(site_id, line_id) WHERE status IN ('RUNNING','PAUSED')`.
     * `batch_phase_history`: append-only `(id, batch_run_id, from_phase_id, to_phase_id, transition_source MANUAL|RULE, actor_or_rule_id, transitioned_at)`.
   * **V16 (Signal Metrics):** `batch_signal_metrics` `(id, batch_run_id, site_id, line_id, tag_code, captured_at, filtered_value, d1_value, d2_value, r2, sample_count, window_sec, valid)` — derivative snapshots scoped to `batch_run_id`; never written to `telemetry_history`.
   * **V17 (Dual-Mode Rules & Proposals):**
     * `batch_run` extensions: `auto_command_armed_at`, `auto_command_arm_epoch`, `auto_circuit_open` (circuit trip + manual re-arm via `PUT /api/batches/{batchId}/automation`).
     * `line_automation_policy`: PK `(site_id, line_id)` FK → `lines`, `auto_command_enabled BOOLEAN DEFAULT false`, `updated_by`, `updated_at`.
     * `recipe_rule`: `(id, recipe_version_id, phase_id nullable, rule_key, name, priority, execution_mode SHADOW|ALERT|PROPOSE_COMMAND|AUTO_COMMAND, condition_jsonb, action_jsonb, dwell_seconds, cooldown_seconds, max_delta_per_command, max_auto_commands_per_hour, max_auto_commands_per_batch, owner_actor_id, enabled)` — DB trigger blocks UPDATE/DELETE when parent `recipe_version.status = 'APPROVED'` (draft-only mutation).
     * `recipe_command_proposal`: `(id, batch_run_id, recipe_rule_id, phase_id, site_id, line_id, tag_code, proposed_value, trigger_vector_jsonb, status PENDING|ACCEPTED|MODIFIED_ACCEPTED|REJECTED|EXPIRED, expires_at, command_id nullable, reviewed_by, reviewed_at, review_note)` — partial unique index on `(batch_run_id, recipe_rule_id) WHERE status = 'PENDING'`.
     * `recipe_rule_execution_log`: append-only `(id, batch_run_id, recipe_rule_id, phase_id, triggered_at, input_vector_jsonb, execution_mode, outcome, command_id nullable, proposal_id nullable)` — UPDATE/DELETE blocked by trigger.
     * `command_audit_logs` provenance (`origin_type`, `batch_run_id`, `recipe_rule_id`, `proposal_id`, `ai_suggestion_id`) insert-only; trigger rejects post-insert provenance mutation (e.g. `UPDATE origin_type`).

8. **Golden Batch Profiles & AI Suggestions (M6.4–M6.5, Flyway `V18`–`V19`, UUIDv7 PKs):**
   * **V18 (shipped M6.4):** `batch_phase_summary` (per-phase telemetry stats, $d_1$/$d_2$ peaks, `command_audit_logs` intervention counts, M5 `logbook_reading` snapshots; upsert on `(batch_run_id, phase_id)`), `golden_batch_profile` `(id, recipe_version_id, name, source_batch_ids UUID[], envelopes_jsonb p10/p50/p90, approved_by, approved_at, active, partial unique active per version)`. **Module** `com.factory.central.batchai` (CLOSED; deps `recipe`, `logbook`, `command :: audit-read` + `command :: ai-spi`, `ingestion :: telemetry-read`, `stream`, `access`/`registry`/`cache`/`quality`). **SPI:** `recipe.BatchProfileReadPort` + `BatchPhaseLifecycleEvent` + `BatchAiContextReadPort`; read-only `TelemetryWindowReadPort`, `BatchCommandInterventionPort`, `LogbookReadingWindowPort`; outbound `command.ai.CommandGuardrailDryRunPort` + `CommandAiSuggestionHook` (suggestion CAS on `POST /api/commands` with `aiSuggestionId` + optional `aiSuggestionActionIndex`). **REST** `GET|POST /api/batch-ai/**` (phase summaries, golden profiles, drift, **M6.5** suggestions generate/list/dismiss). **Access** `BATCH_AI_READ` / `BATCH_AI_ADMIN` / `BATCH_AI_OPERATE`. Config `app.batchai.enabled` (default `false`), `app.batchai.extraction.*`, `app.batchai.golden.*`, `app.batchai.llm.*`, `app.batchai.suggestions.*`, rate-limit + circuit-breaker. Env `BATCHAI_ENABLED`, `BATCHAI_LLM_PROVIDER`, `BATCHAI_LLM_BASE_URL`, `BATCHAI_LLM_API_KEY`, `BATCHAI_LLM_MODEL_ID` (+ compose passthrough).
   * **V19 (shipped M6.5):** `ai_batch_suggestion` `(id, site_id, line_id, batch_run_id, phase_id, trigger_type ON_DEMAND|DRIFT_EVENT|RULE_ALERT, diagnostic_only, model_id, prompt_version, context_snapshot_jsonb, evidence_cited_jsonb, summary_text, confidence_score, proposed_actions_jsonb, guardrail_status, status PENDING|ACCEPTED|MODIFIED_ACCEPTED|REJECTED|EXPIRED, expires_at, created_at, reviewed_by, reviewed_at, review_note, command_id nullable FK → command_audit_logs, dismissal_reason)`. SSE `BATCH_EVENT` `SUGGESTION_CREATED`/`SUGGESTION_UPDATED`. Human writes only via `POST /api/commands` (`origin_type='AI_ASSISTED'`).

9. **Configurable HMI Screens (M7.1, Flyway `V21`+`V23`, UUIDv7 PKs):** `hmi_screen` `(id, site_id, line_id, screen_code, name, is_default, owner_actor_id, …)` FK `lines(site_id,id)`; partial unique default per line. `hmi_screen_version` `(id, screen_id, version_number, status DRAFT|PUBLISHED|ARCHIVED, revision, canvas_*, background_object_key/content_type paired CHECK, elements_jsonb array, referenced_tag_codes TEXT[], config_hash, publish metadata)` — partial uniques one PUBLISHED + one DRAFT per screen; `PUBLISHED` immutability trigger (archive-only); `ARCHIVED` rows deletable (`DELETE …/versions/{id}`) but not updatable; `PUBLISHED` row delete still gated by `smartfactory.hmi_scope_delete` GUC (registry purge + `DELETE /api/hmi/screens/{id}` drops every version, background keys after commit). `POST …/versions/{id}/fork` copies a PUBLISHED/ARCHIVED row into a new DRAFT (source unchanged); `POST …/versions/{id}/republish` (ARCHIVED only, atomic) forks→publishes→deletes source archived so version history does not grow an extra archived row for the same content. Module `com.factory.central.hmi` (CLOSED; `registry`/`access`). SPI `registry.HmiScopeCleanup`. REST `/api/hmi/**`; draft backgrounds `POST|DELETE …/versions/{id}/background?expectedRevision=` (multipart upload / clear + object delete) + `GET` fetch; MinIO `hmi/` prefix (same bucket as logbook).

10. **Area report branding & formats (Flyway `V24`, CLOSED `com.factory.central.report`):** `site_branding` (per-site plant display name + logo object key, MinIO `branding/` outside transactions), `report_format` per `(site_id,line_id,area_id,report_scope)`, `report_format_version` with draft revision CAS + published `rev_no` immutability trigger. Read ports: `logbook :: area-report-read` (`AreaReportReadPort`), `ingestion :: telemetry-read` (`readQualityBuckets`). SPI `registry.ReportScopeCleanup`. REST `/api/report/**` (`REPORT_READ` preview/download/list; `REPORT_ADMIN` branding + format wizard); logbook admin `POST/PATCH /api/logbook/admin/areas`. UI `/logbook/reports`, `/logbook/reports/formats`; Next rewrite `/api/report/:path*`. Tests `SF-RPT-*`.
11. **Console biometric auth (Flyway `V25`):** `actors.bootstrap`, `auth_sessions.login_method` (`PASSWORD|WEBAUTHN|FACE`), enrollment-token `purpose` — complements item 6 human auth / `access.biometric`; REST console `POST /api/auth/login/methods`, WebAuthn/face routes (see § access). Tests console biometric `SF-ACCESS-*` ITs.
12. **End-of-shift email reports (Flyway `V26`, CLOSED `com.factory.central.shiftreport`):** `shift_report_schedule`, `shift_report_recipient`, `shift_report_run` (idempotent claim + `claim_epoch` lease fence), `shift_report_delivery` (append-only + partial unique `uq_shift_report_delivery_sent`). Read SPIs: `ingestion :: telemetry-read` (`ShiftTelemetryReadPort`), `command :: audit-read` (`ShiftCommandAuditReadPort`), `logbook :: shift-read`, `recipe :: shift-read`; site TZ via `RegistryScopeLookup.SiteScopeInfo.timezone`. Optional LLM (`SHIFTREPORT_LLM_*`, fail-closed) + internal `ShiftReportMailSender` (no `JavaMailSender` `@Bean`; `management.health.mail.enabled=false`). REST `/api/shift-reports/**` (`SHIFT_REPORT_READ`/`SHIFT_REPORT_ADMIN`); mutating routes `503` when `SHIFTREPORT_ENABLED=false`; manual `POST .../runs` synchronous on HTTP thread. Sweeper `app.shiftreport.enabled`+`app.scheduling.enabled` → `shiftreport-dispatcher` (pool 1, `AbortPolicy`, `sweepInFlight`); `max-auto-retries` + FAILED backoff on sweeper reclaim only. SPI `registry.ShiftReportScopeCleanup` (preview `shiftReportScheduleCount`; DRAFT delete purges schedules/recipients, retains runs/deliveries). Read-only to plant tables/MQTT. Tests `SF-SR-01..04` (+ scope delete IT in `SF-SR-04`).

### 6.2 Time-Series Hypertable (TimescaleDB)

7. **`telemetry_history`** (Flyway `V3__telemetry_history.sql`; Timescale hypertable on `time`):

   * `time` (TIMESTAMPTZ NOT NULL — partitioning column)

   * `site_id` (VARCHAR NOT NULL)

   * `line_id` (VARCHAR NOT NULL)

   * `tag_code` (VARCHAR NOT NULL)

   * `numeric_value` (DOUBLE PRECISION, nullable)

   * `boolean_value` (BOOLEAN, nullable)

   * `string_value` (VARCHAR, nullable)

   * `quality` (VARCHAR — e.g., `GOOD`, `BAD`, `UNCERTAIN`)

   * *Index:* `(site_id, line_id, tag_code, time DESC)`; lookup index `tag_mappings (site_id, line_id, external_address)`

   * Ingest: MQTT `site/+/line/+/telemetry` + `site/+/edge/status` (heartbeat) + `POST /api/telemetry/ingest`. JDBC batch writer (cap 2000, flush 200/500ms). Cache `app.cache.mode=memory|redis` (`LatestTagCache` + `EdgeHealthCache`). **`LatestTagCache` ignores ingest samples older than the cached `timestamp`** (history still written; fixes post-redeploy edge replay regressing live `ageMs`/`stale`). On edge health recovery (`OFFLINE`/`BACKOFF`/`UNKNOWN` → `ONLINE`/`IDLE`), `EdgeHealthLiveTagRefreshListener` re-publishes cached tags on SSE. Alarms: inclusive warning/critical; `BAD`/`UNCERTAIN` freeze severity. Query: `GET /api/telemetry/latest|/history|/history/stats|/alarms|/edge-status` — latest/alarms/SSE add `ageMs`/`stale`/`staleReason` (Option A+: edge heartbeat drives tag stale; tag-age fallback when `UNKNOWN`; never mutates `quality`). **`GET /api/telemetry/history/stats`** — `from`/`to`/`interval` (`1m`…`1d`), Timescale `time_bucket` + window min/minAt/max/maxAt/avg/`stddev_samp`/`badQualityCount`, per-bucket min/max/`badQualityCount`, ≤1000 buckets. **`GET /api/telemetry/latest`** backfills missing live-tag cache entries from `telemetry_history` only when the DB sample is ≤ `app.staleness.tag-stale-ms` old; backfill severity is `NONE` (no stale false alarms). **`GET /api/telemetry/alarms`** omits samples older than tag-stale age.
   * SSE (M1.5/M1.6/M4.4/M6): `GET /api/stream/telemetry?siteId=&lineId=`; events `TAG_UPDATE` / `ALARM_EVENT` / `EDGE_STATUS` (`EdgeHealthView`) / `COMMAND_UPDATE` (`TIMEOUT` included) / `CRITICAL_WRITE_UPDATE` / `BATCH_EVENT`. Snapshot on connect = `EDGE_STATUS` (site) + latest tags + active alarms. Ingest publishes via non-blocking `TelemetryStreamSink` → bounded `sse-dispatch` (never `send` on MQTT thread). `app.scheduling.enabled` gates `@Scheduled` (`EdgeHealthMonitor`, `CommandTimeoutSweeper`, telemetry flush, stream ping). Cap 32 → `503 STREAM_AT_CAPACITY`.

## 7. MQTT Topic Hierarchy & JSON Contracts

All edge-to-cloud and cloud-to-edge asynchronous communication uses MQTT QoS 1.

### 7.1 Telemetry Stream (Edge $\rightarrow$ Central)

* **Topic:** `site/{siteId}/line/{lineId}/telemetry`

* **Payload:**

```
{
  "messageId": "9b1deb4d-3b7d-4bad-9bdd-2b0d7b3dcb6d",
  "siteId": "INDORE",
  "lineId": "LINE-01",
  "timestamp": "2026-11-19T12:00:01.250Z",
  "readings": [
    {
      "tagCode": "VALVE_101_POS",
      "value": 75.5,
      "dataType": "FLOAT",
      "nodeWritable": true,
      "quality": "GOOD",
      "sourceTimestamp": "2026-11-19T12:00:01.200Z"
    }
  ]
}

```

### 7.2 Governed Command Dispatch (Central $\rightarrow$ Edge)

* **Topic:** `site/{siteId}/line/{lineId}/commands`

* **Payload:**

```
{
  "commandId": "c4a760a8-dbcf-4e14-9f39-645a8e937f12",
  "siteId": "INDORE",
  "lineId": "LINE-01",
  "tagCode": "VALVE_101_POS",
  "protocol": "OPC_UA",
  "externalAddress": "nsu=http://www.prosysopc.com/OPCUA/SimulationNodes/;i=1007",
  "dataType": "FLOAT",
  "targetValue": 50.0,
  "issuedBy": "operator@factory.com",
  "issuedAt": "2026-11-19T12:05:00.000Z"
}

```

### 7.3 Command Acknowledgement (Edge $\rightarrow$ Central)

* **Topic:** `site/{siteId}/line/{lineId}/commands/acks`

* **Payload:**

```
{
  "commandId": "c4a760a8-dbcf-4e14-9f39-645a8e937f12",
  "siteId": "INDORE",
  "lineId": "LINE-01",
  "tagCode": "VALVE_101_POS",
  "status": "ACKED",
  "appliedValue": 50.0,
  "errorMessage": null,
  "executedAt": "2026-11-19T12:05:00.145Z"
}

```

### 7.4 Edge Heartbeat & Health (Edge $\rightarrow$ Central)

* **Topic:** `site/{siteId}/edge/status`

* **Payload:**

```
{
  "siteId": "INDORE",
  "timestamp": "2026-11-19T12:05:10.000Z",
  "plcConnected": true,
  "phase": "UP",
  "appliedVersion": 4,
  "activeProtocol": "OPC_UA",
  "endpointUrl": "opc.tcp://localhost:53530/OPCUA/SimulationServer",
  "bufferedMessagesCount": 0,
  "bufferMaxCapacity": 10000,
  "bufferUtilizationPercent": 0.0,
  "bufferDroppedCount": 0,
  "bufferLastDroppedAt": null
}

```

## 8. Governed Write Command Lifecycle

When an operator submits a setpoint/valve change in Next.js:

1. **UI Confirmation:** Next.js displays a modal showing current value, allowed `[minValue, maxValue]` bounds, and requires a digital logbook `reason`.

2. **API Request:** `POST /api/commands` sent to Central Spring Boot.

3. **Synchronous Backend Guardrails:**

   * Verify user RBAC permissions (`OPERATOR` or `SUPERVISOR`).

   * Verify `tag.writable == true`.

   * Verify `minValue <= targetValue <= maxValue`.

   * If the latest sample already has `observedDataType` or `nodeWritable`, reject `NODE_TYPE_MISMATCH` or `NODE_NOT_WRITABLE` before MQTT. Missing facts still fall through to the edge coercer.

   * Evaluate pluggable `InterlockRule` / `InterlockEvaluator` (e.g., `INLET_VALVE_OPEN` requires same-line `VALVE_101_POS` GOOD finite value ≥ 5 using latest cached tag values). RBAC not enforced until an identity module exists.

   * If any check fails: Persist `REJECTED_VALIDATION` or `REJECTED_INTERLOCK` row in `command_audit_logs` and return HTTP `422 Unprocessable Entity` with clear details.

4. **Dispatch & Audit:** If valid, persist `VALIDATED_DISPATCHED` in `command_audit_logs`, publish to MQTT `site/{siteId}/line/{lineId}/commands`, emit SSE event `COMMAND_UPDATE`, and return HTTP `202 Accepted` with `commandId`.

5. **Edge Execution:** Plant Edge Service receives the MQTT message, writes to the PLC/OPC UA node, verifies the write, and publishes `ACKED` (or `FAILED_EDGE`) to `site/{siteId}/line/{lineId}/commands/acks`.

6. **Completion:** Central Backend consumes the ACK, conditionally updates `command_audit_logs` to `ACKED` or `FAILED_EDGE`, and pushes that final status to Next.js via SSE only when the row actually transitions.

### 8.1 Recipe Rules & AI Provenance on the Single Write Path (M6)

* **Human-in-the-Loop (`PROPOSE_COMMAND` / AI Suggestion):** Neither recipe proposals nor AI suggestions execute writes autonomously. Accepting opens `WriteCommandModal` pre-filled with the vetted `targetValue`, reason, and `proposalId` or `aiSuggestionId` + optional `aiSuggestionActionIndex` (disambiguates multi-action suggestions targeting the same tag), submitting through the standard human `POST /api/commands` flow (AI: suggestion-level CAS (action-index disambiguated) — one `PENDING` → `ACCEPTED`/`MODIFIED_ACCEPTED` per `ai_batch_suggestion` row; `aiSuggestionActionIndex` disambiguates which `proposed_actions_jsonb[]` action is guardrail-`PASSED`/value-compared; duplicate `aiSuggestionId` → `409 AI_SUGGESTION_NOT_PENDING`; recipes unchanged via `proposalId`).
* **Bypass-Human (`AUTO_COMMAND`, Opt-In):** Recipe rules configured as `AUTO_COMMAND` never publish directly to MQTT. They invoke `CommandService.executeRecipeCommand(...)` inside `central-backend` with `requested_by = "system:recipe:{recipeCode}:v{version}:{ruleKey}"` and `origin_type = 'RECIPE_AUTO'` only after passing all five safety gates (approved immutable version, all three kill switches armed, `EdgeHealth == ONLINE` with fresh non-replay `GOOD` signals, in-flight lock + step-size/rate caps + $K=3$ consecutive-failure circuit breaker). `CommandService` then runs the exact same `writable`, `[minValue, maxValue]`, `observedDataType`/`nodeWritable`, `InterlockEvaluator`, `command_audit_logs`, MQTT QoS 1 dispatch, Edge ACK, and timeout sweeper pipeline as human writes.
* **AI Is Strictly Advisory:** `com.factory.central.batchai` never has access to `CommandService.executeRecipeCommand(...)`.

## 9. Local Simulation & Development Environment

Operator dry-run + config cutover: [`DEMO_AND_CONFIG_PLAYBOOK.md`](../DEMO_AND_CONFIG_PLAYBOOK.md) (+ `scripts/Prepare-Demo.ps1`).

Physical PLC hardware is not required for development or QA:

* **OPC UA Simulator:** **Prosys OPC UA Simulation Server** (Free Edition) running locally at `opc.tcp://localhost:53530/OPCUA/SimulationServer` (or `opc.tcp://Tanmay:53530/OPCUA/SimulationServer`).

* **Modbus TCP Simulator:** `ModbusPal` or `Diagslave` on `127.0.0.1:502`.

* **Siemens S7 Simulator:** `Snap7 Server` on TCP port `102` (or Siemens PLCSIM Advanced).

* **Full SCADA Simulator:** Inductive Automation **Ignition Maker Edition** (free up to 10,000 tags).

## 10. Implementation Roadmap & Milestones

Follow this exact sequence when scaffolding and implementing features:

### Milestone 1: Central Control Plane, Persistence & Next.js UI

* **Step M1.1 — Local Infrastructure (`docker-compose.yml`):** Spin up TimescaleDB (`timescale/timescaledb:latest-pg16`), Redis, and Eclipse Mosquitto MQTT broker. Verify DB connection and `mosquitto_pub`/`mosquitto_sub`.

* **Step M1.2 — Spring Boot Skeleton & Seed Data (done):** `central-backend` Maven/Java 21/Boot 3.5; Flyway V1 `sites`/`lines`/`tag_mappings`; idempotent seed (`INDORE`/`PUNE`, 7 tags); `GET /api/registry/tags?siteId=&lineId=` (optional filters). OPC URL via `OPC_ENDPOINT_URL`.

* **Step M1.3 — Tag Registry CRUD API (done):** `POST`/`PUT`/`GET`/`DELETE` for `TagMapping` with filters (`siteId`, `lineId`, `protocol`, `writable`); bounds + warning/critical thresholds; bean validation and stable error codes. `DELETE /api/registry/tags/{id}` → 204; unknown id `TAG_NOT_FOUND`; drops that tag’s latest-cache/alarm entry; history and audit rows stay.

* **Step M1.4 — Telemetry Ingestion, Latest-State Cache & TimescaleDB (done):** MQTT `site/+/line/+/telemetry` + `POST /api/telemetry/ingest`; latest-tag cache (`memory` default / `redis`); threshold alarms + BAD freeze; batch JDBC into `telemetry_history`; `GET /api/telemetry/latest|history|alarms`.

* **Step M1.5 — Live SSE Stream (done):** `GET /api/stream/telemetry` (`SseEmitter`); `TAG_UPDATE` / `ALARM_EVENT` / `COMMAND_UPDATE`; optional `siteId`/`lineId`; non-blocking dispatch; `app.stream.emitter-timeout-ms`; `publishCommand` hook for M1.6.

* **Step M1.6 — Governed Command Engine & Audit Log (done):** `POST /api/commands` (writable, min/max, finite targets, pluggable `InterlockRule`/`InterlockEvaluator`, immutable `command_audit_logs`, MQTT `commands` QoS 1); ACK listener `site/+/line/+/commands/acks` via shared `MqttInboundRouter`; conditional `VALIDATED_DISPATCHED`→`ACKED`|`FAILED_EDGE`; `GET /api/commands/audit`; SSE `COMMAND_UPDATE` on real transitions only.

* **Step M1.7 — Next.js Shell & Live Console (done):** `web-frontend` App Router shell; Site/Line switcher (INDORE/PUNE); generation-scoped SSE + REST snapshot; telemetry table + active alarm banner; control-plane connection health pill.

* **Step M1.8 — Next.js Write Modal, Audit Logbook & Registry UI (done):** `WriteCommandModal` (frozen snapshot + live drift line, typed target readiness incl. `0`/`false`/`""`, confirm gate, `POST /api/commands`, structured `code`/`fieldErrors`); `/audit` filterable logbook (`page` reset on filter change; SSE patches visible `commandId` only); `/approvals` critical write queue (maker-checker; SSE `CRITICAL_WRITE_UPDATE`); `/registry` create/edit/delete (`IDENTITY_IMMUTABLE` site/line; client+server bounds; delete confirms then `DELETE`, history/audit kept). Shared fetch SSE session (`connectTelemetryStream`: one connection, capacity backoff, pause while hidden; `at-capacity` pill). Next rewrite `/api/commands` (+ `/api/commands/:path*`). Sidebar nav (Operations + Configuration) keeps `?siteId=&lineId=`.

### Milestone 2: Plant Edge Service, Edge UI & Live PLC/OPC UA Loop

* **Step M2.1 — OPC UA Connectivity Probe (done):** `plant-edge-service` Eclipse Milo 1.1.8; connect/read/subscribe Prosys Simulation nodes matching M1 seed (7 tags); structured console READ/CHANGE logs; endpoint rewrite; config fail-fast; unreachable server soft-starts; no MQTT yet.

* **Step M2.2 — Per-Tag Deadband Filter & Persistent Store-and-Forward Buffer (done):** Per-tag deadband/COV (`DeadbandFilter`); SQLite WAL `StoreAndForwardQueue` + `TelemetryLink`; OPC UA mid-run loss → backoff reconnect (filter/queue preserved); tests `EDGE-DEADBAND` / `EDGE-BUFFER` / reconnect.

* **Step M2.3 — MQTT Telemetry Publisher (done):** Paho publisher to `site/{siteId}/line/{lineId}/telemetry` (Section 7.1 + `nodeId`); paced drain; residual backlog log; local link health; E2E into Spring Boot ingest + Next.js live console.

* **Step M2.4 — Edge Command Subscriber, PLC Write & ACK Publisher (done):** Subscribe to `site/{siteId}/line/{lineId}/commands`, execute typed writes against the OPC UA server (with Apache PLC4X abstraction ready for S7/Modbus TCP), and publish `ACKED` or `REJECTED` (central stores as `FAILED_EDGE`) to `site/{siteId}/line/{lineId}/commands/acks`.

* **Step M2.5 — Lightweight Edge Device UI (done):** Local status/diagnostics on `127.0.0.1:8081` (yaml `server.address`; container overrides `SERVER_ADDRESS=0.0.0.0` and publishes `127.0.0.1:8081` on the plant PC); `GET /api/edge/status` + static poll UI for OPC UA health, MQTT/buffer, tag deadbands + last observed (holds marked), recent commands.

* **Step M2.6 — End-to-End Verification & Playbook:** Run full loop rehearsal: Next.js write command $\rightarrow$ Spring Boot validation/interlock check $\rightarrow$ MQTT $\rightarrow$ Edge Service $\rightarrow$ Prosys OPC UA Server write $\rightarrow$ ACK $\rightarrow$ Next.js UI & Digital Audit Logbook.

### Milestone 3: Self-Serve Plant Onboarding, Config Sync & Operator Access

* **Step M3.1 — Site, Line & Bulk Tag Registry APIs (done):** Remove the dependency on `RegistrySeedRunner` and manual code changes to add a new plant, production line, or equipment tag list (`RegistrySeedRunner` remains the INDORE/PUNE demo baseline only). Idempotent `POST`/`GET`/`PUT` for Sites and Lines on natural keys (`siteCode`, `lineCode`; retries never create duplicates). `POST /api/registry/tags/batch` JSON/CSV upsert with row-level validation (`minValue < maxValue`, `deadband >= 0`, valid protocol, non-empty `externalAddress`). Lifecycle `DRAFT` / `VERIFIED` / `ACTIVE` on sites, lines, and tags so partial config does not alarm or write; live only when all three are `ACTIVE` (`RegistryLivenessService` gate for ingest, `TAG_NOT_ACTIVE` commands, latest/alarms/SSE; site/line demotion `evictScope`; batch may set `ACTIVE` but never seeds latest-cache). `ActorContext` is a pass-through on mutating registry methods in M3.1 — bootstrap admin + RBAC in M3.2, Spring Security in M4.2. Test: create site + line via API; import a multi-tag reactor batch with one invalid row (clear row-level errors); re-import stays idempotent.

* **Step M3.2 — Actor Identity Abstraction & Bootstrap Admin Access (done):** `ActorContext` + `AccessInterceptor`/`AccessPolicy`/`BootstrapActorResolver`; `APP_BOOTSTRAP_TOKEN`/`X-Setup-Token` → `ONBOARDING_ADMIN`; `actors` directory + `X-Actor-Id`; registry mutations admin-only; commands `OPERATOR`|`SUPERVISOR`; `requested_by`/`issuedBy` from actor id (accept + reject); tests `SF-ACCESS`. M4.2 replaces `ActorResolver` only. M3.3 registered `POST /api/onboarding/probe` as `ONBOARDING_PROBE`.

* **Step M3.3 — Edge OPC UA Connection & Tag Read Probe (done):** `POST /api/onboarding/probe` on edge and Central. Edge dials OPC UA; Central gates (`ONBOARDING_PROBE` / admin) and forwards the validated `byte[]` to `${EDGE_BASE_URL:http://127.0.0.1:8081}` (single-edge dev assumption). Per-tag diagnostics: reachability, sample value, data type, quality `GOOD` / `BAD` / `UNREACHABLE`. Empty `nodeIds` is the M3.5 Step 2 reachability probe. Flag `app.onboarding.probe-enabled` defaults off (interim scanner gate while the bootstrap token is in the UI; M4.2 closes that). See §5.2 M3.3. Tests `EDGE-PROBE`; milestone sign-off recorded: `OnboardingProbeProsysIT` 6/6 against live Prosys (incl. `EDGE-PROBE-M33` combined `i=1001`/`i=1002`/`i=999999`; Surefire `plant-edge-service/target/surefire-reports/…OnboardingProbeProsysIT.*`); probe logs show `advertised=opc.tcp://Tanmay:53530/…` rewritten to `localhost`.

* **Step M3.4 — Single-Source Registry-to-Edge Config Sync (done — see §5.2 M3.4):** Versioned active manifest `GET /api/edge/{siteId}/config` (active lines, tag addresses, deadbands, writable flags). `plant-edge-service` fetches/syncs its active tag list on startup and on config-version updates via HTTP conditional GET polling (`If-None-Match`/`ETag`); one site per edge process (`EDGE_SITE_ID`); site-scoped MQTT command subscriptions (`site/{siteId}/line/+/commands`); last-known-good atomic JSON snapshot (`edge-config.json`) on disk so a WAN-outage restart still loads mappings (SQLite stays strictly for the telemetry WAL buffer). Hot-reload applies without restarting the OPC UA client: per-tag lenient accept/reject, parked-subscription swap, and a first-class `IDLE` phase when no tag is active. Test: add a tag in `/registry`; edge polls and publishes it with no YAML edit and no container restart; restart edge with the backend stopped and confirm snapshot fallback.

* **Step M3.5 — Guided 2-Step Onboarding + Tag Registry commission (UI in place):** `/onboarding` = site/line create-or-select + endpoint reachability probe (`POST /api/onboarding/probe`); sessionStorage `sf-onboarding-wizard-v1:{siteId}:{lineId}` holds tested `endpointUrl`/`securityMode` + `endpointProbePassed` for handoff. `/registry` = equipment template import (`buildBatchRows` + batch API), per-tag CRUD, and **Activate & verify** card (probe OPC UA tags on tested endpoint → parent-then-tag ACTIVE → smoke stream / Live link). Next rewrite `/api/onboarding/:path*` uses `BACKEND_ORIGIN`. Catalog hook `useRegistryCatalogSelection` (own fetch generation, `cache: 'no-store'`, `catalogError` before zero-line empty) feeds Live, Registry, Audit, and Onboarding; URL ids stay case-sensitive (trim only). Live SSE and Write mount only when site, line, and tag are all `ACTIVE`; feed badge is Pending Activation / No Data Yet / Live / UNCERTAIN / BAD (no M4.4 staleness). Wizard create accepts only POST 201 (GET or POST 200 is a collision); endpoint probe `reachable && error == null`. Import preserves lifecycle and unedited safety fields and requires a GOOD probe before changing an ACTIVE protocol, address, or endpoint. Tests `SF-M35`. Manual Prosys walkthrough for `SITE-TEST` / `REACTOR-01` remains the sign-off.

* **Step M3.6 — Onboarding Playbook & Pre-Cutover Checklist (done):** `com.factory.central.onboarding` CLOSED modulith; classpath catalogs `onboarding/equipment-templates.json` + `onboarding/pre-cutover-checklist.json` (copy through M4.5 hardened posture). OPEN APIs: `GET /api/onboarding/templates`, `GET /api/onboarding/templates/{templateKey}?format=csv|json&siteId&lineId&endpointUrl&download`, `GET /api/onboarding/checklist` (+ optional `category`) — checklist DTO has **no** `probeEnabled`/`EDGE_BASE_URL`/runtime context; **no Next.js checklist UI** (playbook §1 + API only). `app.registry.seed-enabled` (`APP_REGISTRY_SEED_ENABLED`, default **false** in `application.yml` and compose; opt-in INDORE/PUNE demo via `true`; IT baseline `central-backend/src/test/resources/application.yml` sets `true`; `ColdStartDryRunIT` overrides `false`) gates `RegistrySeedRunner`. UI: `/onboarding` demo banner + `POST /api/registry/demo/clear`; Step 1 ⋮ delete line/site; `/registry` Sites & Lines panel (lifecycle + type-to-confirm delete preview) + import templates + commission card; `PLANT_ONBOARDING_PLAYBOOK.md`. Tests `SF-M36` (`OnboardingTemplateApiIT`, `OnboardingChecklistApiIT`, `ColdStartDryRunIT`, edge `MultiPlantProvisioningIsolationTest`, frontend template catalog tests).

### Milestone 4: Production Hardening, Reliability & Scale

* **Step M4.1 — Broker Auth, ACLs & TLS Transport (done):** Mosquitto TLS `:8883`, `allow_anonymous false`, `passwd` + per-site ACL (`edge-{siteId}` username shared by both Paho client IDs). Central + edge Paho `ssl://` + optional PEM CA; `MqttCommandClient.isConnected()` requires successful ACL subscribe (not TCP alone). Caddy terminates HTTPS (`routes.caddy`, SSE unbuffered). `EdgeConfigClient` optional `CENTRAL_CA_CERT_PATH`; `GET /api/edge/{siteId}/config` is `EDGE_CONFIG_READ` (M4.2). Dev: `scripts/Generate-DevTls.ps1`. Tests `GW-M41` / `EDGE-M41` / `SF-M41`.

* **Step M4.2 — Full Authentication & RBAC Enforcement (done):** Spring Security `SessionCookie` + `EdgeToken` filters → `SecurityContextActorResolver`; `AccessInterceptor` unchanged RBAC matrix. Next.js `/login`, `AuthProvider`, role-gated registry/commands/onboarding UI; `credentials: "same-origin"`. Per-site `edge_site_credentials` + `EDGE_CONFIG_TOKEN` on `plant-edge-service`; 401/403 on config poll preserve snapshot. Env: `APP_ADMIN_*`, `APP_EDGE_BOOTSTRAP_TOKENS` (dev seed only). Tests `SF-M42`, `EDGE-M42`.

* **Step M4.3 — OPC UA Security Policies (Sign / SignAndEncrypt) & Trust Store (done):** Edge-local `OPC_UA_*` + file-backed PKI/trust store; `SECURITY_REJECTED` recovery via loopback trust API; probe `Sign` parity. See §5.2 M4.3. Tests `EDGE-SEC-M43-*` / `EDGE-PROBE-M43-04`.

* **Step M4.4 — Heartbeat, Staleness Detection & Command Timeout Sweeper (done):** Edge `EdgeHeartbeatPublisher` → `site/{siteId}/edge/status` (§7.4: `phase`, `appliedVersion`, `bufferedMessagesCount`). Central `EdgeHealthCache` + `EdgeHealthEvaluator` + `GET /api/telemetry/edge-status` + SSE `EDGE_STATUS`; `LatestTagStateResponse`/`TAG_UPDATE` gain `ageMs`/`stale`/`staleReason` (`IDLE` never stale/offline). `CommandTimeoutSweeper` → `TIMEOUT` (Flyway V10); late ACK = 0-row update + WARN, no SSE. Edge cmds: `cleanSession=false`, `MqttDefaultFilePersistence`, `@Order(1)` config snapshot seeds `CommandDispatcher`, `command-max-age-ms`, stable `{clientId}-{siteId}-commands`. Next: `useEdgeHealth` at LiveConsole, `EdgeHealthBanner`, `TagAgeCell`, `TIMEOUT` in modal/audit. Tests `SF-M44-*` / `EDGE-M44-*` / `GW-M44-*`.

* **Step M4.5 — TimescaleDB Lifecycle, Buffer Backpressure, Metrics & Backups (done):** Flyway V11 `telemetry_history` only: 1d chunks, compress after 7d (`segmentby` site/line/tag), retain 90d. Edge SQLite `buffer_metadata` + `BufferStats`; heartbeat §7.4 buffer fields → Central `EdgeHealthView` + SSE `EDGE_STATUS` + `EdgeHealthBanner`; local edge UI capacity/utilization/drops banner. Actuator loopback `health,info,prometheus` (Central `AccessRoute` OPEN for those paths; Caddy still blocks public `/actuator*`); Micrometer gauges (`edge.site.*`, ingest queue, SSE subscribers, MQTT link, edge buffer). `infra/monitoring/alerts.yml`; `scripts/*TimescaleDb*` + `infra/backup/` cron + runbook. `management.prometheus.metrics.export.enabled=true`; `simple` export off. Tests `SF-M45-01` / `EDGE-M45-02` / `SF-M45-03` / `OPS-M45-04`.

* **Step M4.6 — Additional Drivers & Alarm Workflow Expansion (As Needed):** Concrete S7, `MODBUS_TCP`, or `BACNET_IP` adapters/gateways only for protocols a target line actually needs. Alarm acknowledgement, shelving, and external notifications only after telemetry and command reliability are proven.

### Milestone 5: Digital Logbook (Station Shift) Integration

* **Scope & Guardrails:** Manual round-reading logbook (StationShift / sibling `digital-logbook` behavior) on the central control plane only (`central-backend` + `web-frontend`). No MQTT, no edge changes, no writes into `telemetry_history` (automatic telemetry and governed commands stay on `telemetry_history`, `command_audit_logs`, M1.8 `/audit`). Complements M1.8: commands = "what we changed on the plant with a reason"; round logbook = "what operators physically read and when" with optional photo evidence. New Spring Modulith module: `com.factory.central.logbook` (CLOSED), re-ported under SF `AccessRoute`/`AccessPolicy` (not a submodule copy). Server `recorded_at` from JVM clock only; UUIDv7 generated in Java (`uuid-creator`, PG 16 lacks native `uuidv7()`); append-only readings with transaction-local trigger-gated correction; evidence/reference blobs in S3-compatible/MinIO (`docker-compose.cloud.yml`, `docker-compose.yml`, and `docker-compose.dev.yml`, not Postgres `bytea`); short DB TXs (no object-store or external HTTP I/O inside `@Transactional`); catalog scoped by `site_id` + `line_id` (aligned with `ConsoleHeader` / `?siteId=&lineId=` and M3.1 `RegistryLivenessService` `ACTIVE` gate).
* **Dual-UI, Biometric Field Auth & Admin-Approved Edits:** Separate Next.js route groups & layouts for the two workflows — **(1) Field operator UI `(field)/round/*`:** dedicated `FieldLogbookLayout` (no `ConsoleHeader`, no Live/Audit/Registry chrome, mobile-first distinct theme), **strictly tab-based** (`Enter` | `History` | `Trends`), gated by **Option A passwordless / actor-select WebAuthn (`userVerification: required`)** on `/round/sign-in` (`AccessAction.OPEN` challenge/verify) which mints **both** an `auth_sessions` `SF_SESSION` cookie (for M4.2 `SecurityContextActorResolver`) and a short-lived HttpOnly round step-up cookie bound to `actor_id` (no duplicate user store). Enrollment runs on the operator's field device via a short-lived single-use enrollment token/QR issued by `ONBOARDING_ADMIN` on `/logbook/field-access` (desktop admin cannot enroll a phone's platform authenticator). Note: shared shop-floor tablets cannot prove individual operator attribution via OS platform biometrics alone (prefer per-operator phones or hardware FIDO2 keys; optional DeepInfra face-match parity carries DPDP/privacy, WAN-dependency, and liveness/spoofing trade-offs); **(2) Control-plane console `(console)/logbook/*`:** standard SCADA console (`ConsoleHeader`, `?siteId=&lineId=`, M4.2 `SF_SESSION` auth) for catalog, QR assets, field-credential enrollment tokens/revocation, supervisor monitor, CSV export, and **admin approval queue**. Edits/deletes follow a **maker-checker** flow: operators/supervisors submit correction requests; **`ONBOARDING_ADMIN` approves/rejects** (never direct in-place supervisor PATCH; never self-approval).

* **Step M5.1 — Schema, Catalog APIs, Field Credentials & RBAC (shipped):** Flyway tables: `logbook_area` (scoped to `(site_id, line_id)`, composite FK → `lines(site_id, id)`), `logbook_equipment` (`site_id`, `line_id`, `business_id`, `qr_token` UUID, `active`; composite FK `(site_id, line_id)` → `lines(site_id, id)` matching `tag_mappings`; unique natural upsert key `(site_id, line_id, business_id)`; index `(site_id, line_id, active)`), `logbook_parameter` (`equipment_id`, `name`, `unit`, `min_value`, `max_value`, `active`, nullable `linked_tag_id` FK → `tag_mappings(id) ON DELETE SET NULL` validated to same `(site_id, line_id)`, nullable `discrepancy_delta DOUBLE PRECISION` for M5.7; unique natural upsert key `(equipment_id, name)`), `actor_webauthn_credentials` (FK → `actors.id`, opaque random `user_handle BYTEA` — never PII, `credential_id BYTEA UNIQUE`, `public_key_cose BYTEA`, `sign_count BIGINT`, `transports`; accept `sign_count = 0` for synced passkeys and enforce strict monotonicity when `> 0`; optional `actor_face_reference` blob key/metadata), `logbook_credential_enrollment_tokens` (short-lived single-use hashed token, `actor_id`, `expires_at`, `consumed_at`). Reading indexes belong in M5.2 once `logbook_reading` exists. `AccessAction`: `LOGBOOK_READ` (`VIEWER`+), `LOGBOOK_WRITE` (`OPERATOR`|`SUPERVISOR` + valid biometric step-up), `LOGBOOK_ADMIN` (`ONBOARDING_ADMIN`), `LOGBOOK_CORRECTION_REQUEST` (`OPERATOR`|`SUPERVISOR`; assignment gate in M5.6), `LOGBOOK_CORRECTION_APPROVE` (`ONBOARDING_ADMIN`). Register explicit `AccessRoute` mappings for `/api/logbook/**` so supervisor monitor reads live under `/api/logbook/monitor/**` (`LOGBOOK_READ`) rather than colliding with `/api/logbook/admin/**` (`LOGBOOK_ADMIN`), and field auth/enrollment endpoints (`/api/logbook/field/auth/challenge|verify`, `/api/logbook/field/credentials/register/options|verify`) are `AccessAction.OPEN`. APIs: `GET /api/logbook/equipment/by-qr/{qrToken}` (auth; resolves site/line); `GET|POST /api/logbook/admin/catalog/import|export|template` (`.xlsx`: `equipment_id`, `area`, `parameter`, `unit`, `min_value`, `max_value` scoped by `siteId&lineId`; re-import upserts on natural keys and **never regenerates `qr_token`**; harden parser with max upload size, max row count, and Apache POI `ZipSecureFile` inflate-ratio/XXE caps for CX23); `GET /api/logbook/admin/equipment`; `DELETE` equipment/parameter (hard-delete in M5.1; deactivate-if-readings-exist guard wired in M5.2 once `logbook_reading` exists); `POST /api/logbook/admin/actors/{id}/field-credentials/enrollment-token` + `GET|DELETE /api/logbook/admin/actors/{id}/field-credentials` (`ONBOARDING_ADMIN`) + `POST /api/logbook/field/credentials/register/options|verify` (token-gated, run on operator's device). QR payload URL: `{PUBLIC_BASE_URL}/round/scan/{qr_token}`. Respect M3.1 `RegistryLivenessService` (`ACTIVE` site/line gate for round submissions). Tests `SF-M51` (`LogbookCatalogApiIT`, `LogbookRbacIT`, `tag_mappings` delete sets `linked_tag_id = NULL`, re-import preserves `qr_token`, `.xlsx` zip-bomb/row-cap/row-level errors, non-admin credential denial).

* **Step M5.2 — Round Reading Ingest, Biometric Step-Up, History & Series (shipped):** Tables (UUIDv7 PKs generated in Java via `uuid-creator`, stored in PG 16 `UUID`): `logbook_reading` (`site_id`, `line_id`, FK `equipment_id`, FK `parameter_id`, `value_text`, `value_numeric` nullable derived server-side from `value_text` rejecting `NaN`/`Infinity`, `recorded_by` actor id, `recorded_at` TIMESTAMPTZ JVM clock, `client_captured_at` nullable metadata, `evidence_object_key` nullable, `updated_by` nullable, `idempotency_key` with unique constraint `(idempotency_key, parameter_id)` so slow-network retries never double-insert; indexes `(parameter_id, recorded_at DESC)`, `(equipment_id, recorded_at DESC)`, `(site_id, line_id, recorded_at DESC)`) + `logbook_reading_correction` append-only (`reading_id UUID NOT NULL` with **no FK** to `logbook_reading` so M5.6 physical DELETE preserves audit, `action` `UPDATE`|`DELETE`, `request_id`, snapshotted `equipment_id`, `parameter_id`, `recorded_by`, `recorded_at`, `prior_value_*`, `new_value_*`, `evidence_object_key` — retaining MinIO blob on delete, `corrected_by` approving admin, `corrected_at`). Wire M5.1 catalog `DELETE` deactivate-if-readings-exist guard now that `logbook_reading` exists. Triggers: `logbook_reading` immutable except transaction-scoped `SELECT set_config('stationshift.reading_correction', 'on', true)` (`SET LOCAL` equivalent — **never** session-level `SET`, preventing HikariCP pool leak) with identity/timestamp/evidence frozen on correction (ported from `digital-logbook`; enabled only inside M5.6 short `@Transactional` approval TX). Field biometric auth: `POST /api/logbook/field/auth/challenge|verify` (`AccessAction.OPEN`; single-use challenge TTL 60–120s; assert WebAuthn `UV` User Verified bit — not just `UP` — plus exact `origin`, `rpId`, and `sign_count` monotonicity when `> 0`; optional DeepInfra face verify outside `@Transactional`) → mints both `auth_sessions` `SF_SESSION` cookie and short-lived HttpOnly round step-up cookie bound to `actor_id`. `POST /api/logbook/readings` JSON + multipart (payload + optional evidence + client-generated `submissionId`/`Idempotency-Key`; requires `SF_SESSION` + valid step-up + Spring Security CSRF protection on multipart `FormData` e.g. custom header/CSRF token alongside `SameSite=Lax`; validates parent site/line `ACTIVE` via `RegistryLivenessService`, all `parameterId`s belong to active `equipmentId`, ≥1 non-empty value server-side; UI skips blank parameters); `GET /api/logbook/readings/history` (`qrToken`, optional `parameterId`, `from`/`to`, `page`, `size`; stubs `correctionRequestStatus` as `null` until M5.6 wires the join); `GET /api/logbook/readings/series` (raw numeric points cap 500; optional `interval` → `summary` + `time_bucket` buckets, same whitelist/cap as telemetry stats). No ingest via MQTT or `POST /api/telemetry/ingest`. Tests `SF-M52` (`LogbookReadingsIntegrationTest`, missing/expired step-up → 403, `UV=false`/replayed challenge rejected, idempotent retry deduplication, inactive site/line rejected, trigger blocks illegal UPDATE/DELETE, HikariCP pool test proving `stationshift.reading_correction` is empty on next connection checkout after both commit and rollback).

* **Step M5.3 — Evidence Object Storage (Cloud + Dev Compose) (done):** `alpine/minio` + `minio-init` (`amazon/aws-cli` `s3 mb`, idempotent head-bucket) in `docker-compose.yml`/`docker-compose.cloud.yml` (256M/192M init; official `minio/minio` Hub/Quay pulls are blocked — community `alpine/minio` + wget healthcheck); `LOGBOOK_OBJECT_*` on `central-backend`; `LogbookEvidenceService` + `S3LogbookObjectStorage`; `GET .../evidence`; Caddy `request_body 12MB`; tests `SF-M53`.

* **Step M5.4 — Split UIs: Tab-Based Field Capture & Console Admin/QR (done):**
  * **Layout & Dev Proxy Refactor:** Move `ConsoleHeader` out of root `app/layout.tsx` into `(console)/layout.tsx` and move existing `/`, `/registry`, `/audit`, `/onboarding` under `(console)/` so `(field)/round/*` renders with zero console chrome; add `/api/logbook/:path*` to Next.js rewrites for local dev (matching §5.3).
  * **M5.4a Field UI (`(field)/round/*`):** Dedicated `FieldLogbookLayout` (no `ConsoleHeader`, mobile-first touch targets, distinct amber/zinc field theme). `/round/sign-in` (passwordless/actor-select WebAuthn fingerprint/face unlock minting `SF_SESSION` + step-up; handles single-use enrollment token/QR to run `navigator.credentials.create()` on the operator's phone; optional face camera fallback), `/round` (browser camera QR scanner backed by JS/WASM `@zxing/browser` or `html5-qrcode` since `BarcodeDetector` is unavailable on iOS Safari), `/round/scan/[token]` **strictly tab-based** (`Enter` | `History` | `Trends` only; `sessionStorage` QR scan grant is an explicit UX safeguard against accidental bookmarked writes — not a security boundary — unlocking `Enter` after camera scan while direct links default to `History`/`Trends`). Client-side out-of-range hints from parameter `min`/`max` (submit allowed with warning). `History` tab shows pending/approved/rejected status badges and "Request correction" trigger — never inline edit/delete.
  * **M5.4b Console Admin, QR & Field Access (`(console)/logbook/*`):** Admin QR endpoints `GET /api/logbook/admin/qr/{equipmentUuid}.png`, `GET /api/logbook/admin/qr/batch?siteId=&lineId=&area=` (scoped by required `siteId` + optional `lineId` to avoid cross-site area collisions; streamed ZIP entries `{lineId}/{area}/{businessId}_{id8}.png`, folder `no-area` when unset; max-count cap). Console pages `/logbook/catalog`, `/logbook/qr`, `/logbook/field-access` (generate single-use enrollment token/QR for operator phone; list/revoke WebAuthn/face credentials). `authPolicy`: `canReadLogbook`, `canWriteLogbook`, `canAdminLogbook`, `canApproveLogbookCorrection`. `ConsoleHeader` nav adds "Round logbook" → `/logbook/monitor?siteId=&lineId=` (never `/round`).
  * Tests `SF-M54` (frontend Vitest for QR grant, tab-only field isolation, range hints, mocked WebAuthn step-up & enrollment flow; API IT for `by-qr` & site-scoped QR PNG/ZIP).

* **Step M5.5 — Supervisor Monitor Board & Readings CSV Export (Console Only) (shipped):** `GET /api/logbook/monitor/overview?siteId=&lineId=&from=&to=` (`LOGBOOK_READ` — outside `/admin/**` so `SUPERVISOR`/`VIEWER`/`ONBOARDING_ADMIN` all have access; required `siteId`, optional `lineId`) backed by `DISTINCT ON (parameter_id) ... ORDER BY parameter_id, recorded_at DESC` using the M5.2 `(parameter_id, recorded_at DESC)` index → equipment/parameters latest value, status `ok`|`out_of_range`|`no_reading`, readings/operators in window, bounded recent feed (default ~12h, max ~93d). Console `/logbook/monitor`: filters attention/quiet, search, area; trend drill-down reuses Live chart patterns; supervisors may open "Request correction" modal (reason + proposed value/delete), never direct edit. `GET /api/logbook/admin/readings/export?siteId=&lineId=&from=&to=` streaming CSV (UTF-8 BOM, keyset pagination on `(recorded_at, id)` with UUIDv7 for constant-memory streaming; omit deleted rows; neutralize CSV formula injection on non-numeric `value_text`/`reason` starting with `=`, `+`, `-`, `@`, `\t`, `\r`); `GET /api/logbook/admin/readings/export/count?siteId=&lineId=&from=&to=`. Console `/logbook/export` count preview + download (`ONBOARDING_ADMIN` only). Tests `SF-M55` (supervisor 200 on `/monitor/overview`, non-admin 403 on export, multi-site isolation, CSV formula neutralization).

* **Step M5.6 — Admin-Approved Corrections, Operator Assignment & Audit Feed (shipped):** Tables: `logbook_correction_request` (UUIDv7 PK, `reading_id UUID NOT NULL` with **no FK** to `logbook_reading`, `action` `UPDATE`|`DELETE`, `proposed_value_text`, `proposed_value_numeric`, `reason`, `requested_by`, `requested_at`, `status` `PENDING`|`APPROVED`|`REJECTED`, `reviewed_by`, `reviewed_at`, `review_note`; partial unique index `uq_pending_correction_per_reading ON logbook_correction_request (reading_id) WHERE status = 'PENDING'` returning `409 Conflict` on duplicate pending requests; DB `CHECK (reviewed_by IS NULL OR reviewed_by <> requested_by)` + service guard preventing self-approval), `logbook_operator_supervisor` (PK `(operator_actor_id, supervisor_actor_id, site_id)`, `assigned_at`; validate `OPERATOR`/`SUPERVISOR` roles on assign), append-only `logbook_audit_events`. `OPERATOR` (own readings) or `SUPERVISOR` (own or assigned operators where assignment `site_id` matches the target reading's site) submits `POST /api/logbook/correction-requests` (`LOGBOOK_CORRECTION_REQUEST`). `ONBOARDING_ADMIN` manages assignments (`POST|DELETE /api/logbook/admin/assignments`) and reviews requests (`GET /api/logbook/admin/correction-requests?status=PENDING`, `POST .../correction-requests/{id}/approve|reject`, `LOGBOOK_CORRECTION_APPROVE`). On **approve** only (short `@Transactional`): transition request via atomic CAS `UPDATE ... SET status='APPROVED', reviewed_by=?, reviewed_at=?, review_note=? WHERE id=? AND status='PENDING'` (assert `rowsAffected == 1`, mirroring M1.6 `command_audit_logs`), execute `SELECT set_config('stationshift.reading_correction', 'on', true)` (transaction-local), insert full snapshot row into `logbook_reading_correction` (retaining MinIO evidence blob on DELETE), apply update or physical delete to `logbook_reading`, append `logbook_audit_events`. Reject also uses atomic `WHERE id=? AND status='PENDING'` CAS, marks `REJECTED` with note, and leaves `logbook_reading` untouched. Wire `correctionRequestStatus` join into M5.2 `GET /api/logbook/readings/history`: approved `UPDATE` stays in History with `APPROVED` badge; approved `DELETE` removes the row from History while preserving full trace + evidence in `/logbook/audit` and `logbook_reading_correction`. Console `/logbook/approvals` queue (admin only: before/after diff, evidence preview, requester, reason). Audit API `GET /api/logbook/admin/audit` (kinds: `area`, `equipment`, `parameter`, `assignment`, `field_credential`, `correction_requested`, `correction_approved`, `correction_rejected`; paginated + kind filter; explicit JDBC rows, no Envers). Optional second tab on `/audit` ("Round readings") without breaking M1.8 command filters. Tests `SF-M56` (`ReadingCorrectionApprovalIT`, duplicate pending → 409, self-approval denial, site-mismatched/unassigned-operator request denial, non-admin approve denial, concurrent CAS race test, reading unchanged while `PENDING`/`REJECTED`, physical delete preserves `logbook_reading_correction` + MinIO blob, HikariCP `set_config` cleared after commit/rollback).

* **Step M5.7 — Registry Linkage, Discrepancy Hints & Shift Timeline (shipped):** `linked_tag_id` + `discrepancy_delta` on parameters; live enrichment via Modulith ports `ActiveTagLookup`, `LatestTelemetryReader`, `DiscrepancyEvaluator` (`LinkedTelemetryView` when tag ACTIVE). **Discrepancy split:** `GET /api/logbook/monitor/overview` passes latest saved manual numeric per parameter → server `discrepancyFlag` vs live (supervisor board). `GET /api/logbook/equipment/by-qr/{qrToken}` intentionally **does not** load prior shift readings — enrichment uses empty manual map so server `discrepancySuppressedReason` is typically `MANUAL_VALUE_MISSING`; Field Enter tab uses `evaluateClientDiscrepancy(manualValueText, discrepancyDelta, live)` on the in-progress entry so hints follow what the operator is typing, not stale saved values (would false-warn before entry). `GET /api/logbook/shift-timeline` (`LOGBOOK_READ`, 31d max, paginated merge command audit + readings + approved corrections; UI `/logbook/timeline`). Admin: `GET /api/logbook/admin/active-tags`, `POST /api/logbook/admin/parameters/from-active-tags`. Tests `SF-M57`.

* **Step M5.8 — Playbook, Docs & Sign-Off (shipped):** `LOGBOOK_ROUND_PLAYBOOK.md` + cross-links in `USING_THE_APP.md` / `DEMO_AND_CONFIG_PLAYBOOK.md`; dev HTTPS path `scripts/Generate-DevTls.ps1` / `generate-dev-tls.sh` (`DEV_DOMAIN` default `sf.local`, `PUBLIC_BASE_URL`/`LOGBOOK_WEBAUTHN_*` on `docker-compose.dev.yml` / `docker-compose.cloud.yml`); manual sign-off checklist (gloved-phone WebAuthn + QR over HTTPS, no `ConsoleHeader` on `/round`, idempotent ingest, pending correction immutability, audit + export parity, zero round rows in `telemetry_history`). Matrix tags `SF-M51`..`SF-M58`. Automated smoke: `LogbookSignOffSmokeIT`, `LogbookDevHttpsHygieneTest`, Vitest `LogbookSignOffSmokeM58.test.tsx`.

* **Explicitly out of M5 (future / separate):** email OTP onboarding, duplicate auth user store, writing manual readings to TimescaleDB hypertables, edge-buffered offline round queue (WAN-only evidence upload retry may be a later PWA step).

### Milestone 6: Recipe-Driven Rule Execution (d1/d2) & AI-Assisted Batch Suggestions

* **Scope & Guardrails:** Central control plane only (`central-backend` + `web-frontend`); zero `plant-edge-service` or MQTT contract changes; no new message brokers or vector databases. Two `CLOSED` Spring Modulith modules: `com.factory.central.recipe` (process context, recipes, batches, $d_1$/$d_2$ signal engine, dual-mode rule evaluator) and `com.factory.central.batchai` (golden batch profiling, drift calculator, LLM client & deterministic guardrail pre-filter; `recipe` never depends on `batchai`). Single governed write path (`CommandService`) enforced for both human-confirmed proposals and opt-in `AUTO_COMMAND` rules. AI suggestions are strictly advisory (human-in-the-loop only), grounded in structured 4-layer PostgreSQL process metadata, and execute all LLM HTTP I/O outside `@Transactional`. Derivative calculation and rule execution run 100% locally with zero WAN/AI dependency. All new UI screens live under `(console)/`; `(field)/round/*` remains isolated.

* **Step M6.1 — 4-Layer Process Context, Versioned Recipes & Batch Run Lifecycle (shipped):** CLOSED `com.factory.central.recipe` (JDBC; deps `registry`/`access`/`logbook` only). Flyway `V15` (`line_process_profile`, `tag_process_semantics` + `control_effects_jsonb`, `recipe`/`recipe_version`/`recipe_phase` with DB immutability on `APPROVED`, `batch_run` partial unique active `(site_id,line_id)`, append-only `batch_phase_history`; UUIDv7 in Java). `AccessRoute` `/api/recipes/**` + `/api/batches/**`; `RECIPE_READ`/`RECIPE_WRITE`/`RECIPE_APPROVE`/`BATCH_OPERATE`. Services use txn row locks: `recipe`/`recipe_version FOR UPDATE` on version/phase/approve/archive; `recipe_version FOR SHARE` on batch create/start; `batch_run FOR UPDATE` on lifecycle/transition. Approve re-validates phase tags + `config_hash` at lock. `RegistryScopeDeleteService` + `BatchRunRetentionGuard` (`batchRunCount(siteId,lineId|null)` → `409 BATCH_HISTORY_EXISTS`). `LogbookEquipmentLookup` port. `app.recipe.*` caps. Tests `SF-M61` (`ProcessContextApiIT`, `RecipeLifecycleApiIT`, `BatchRunLifecycleApiIT`, `RecipeRbacIT`).

* **Step M6.2 — Online Signal Processing: First & Second Derivative Engine ($dx/dt$, $d^2x/dt^2$) (shipped):** Flyway `V16` (`batch_signal_metrics`). CLOSED `com.factory.central.recipe.signal` via Modulith deps `cache`/`ingestion`/`stream`/`quality` + listener ports (`TelemetrySampleListener`, `EdgeHealthListener`, `RegistryLivenessListener`, `BatchStreamSink`). `BatchSignalEngine` per-line `reconcileLine` (txn `afterCommit` from `BatchRunService`, `lastResetSeq` + `forceResetWindows` on start/resume). Non-blocking ingest subscriber feeding bounded per-tag sliding windows for tags referenced by the active batch's recipe. Noise-resistant rolling quadratic OLS ($y(t) \approx a + b(t-t_0) + \frac{1}{2}c(t-t_0)^2$, closed-form $3\times 3$ solve, $N_{\min} \ge 5$) producing filtered value $\hat{y}=a$, $d_1=b$, $d_2=c$, and goodness-of-fit $R^2$ (linear OLS mode $N_{\min} \ge 3$ when only $d_1$ is needed). Guardrails: `GOOD` finite numeric samples only; reset window on `BAD`/`UNCERTAIN`, gap $> \Delta t_{\max}$, `stale == true`, or `EdgeHealth != ONLINE`; classify store-and-forward backlog samples (`now - sourceTimestamp > maxLiveSkewMs`) as `REPLAY` so WAN recovery never fires live rules; recipe approval flags deadband-vs-window compatibility warnings when a tag's configured deadband is too coarse for a $d_1$/$d_2$ rule. API `GET /api/batches/{batchId}/signals/live`; live summaries streamed on `BATCH_EVENT`. Tests `SF-M62` (synthetic linear ramps, parabolic runaways, noisy sinusoids, deadband step-hold artefacts, `BAD` quality resets, WAN backlog replay suppression).

* **Step M6.3 — Dual-Mode Declarative Recipe Rule Evaluator (shipped):** Flyway `V17` (`line_automation_policy`, `recipe_rule`, `recipe_command_proposal`, append-only `recipe_rule_execution_log`, `command_audit_logs` insert-only provenance columns + updated immutability trigger). Bounded `recipeRuleEvalExecutor` + `RecipeRuleEvalDispatcher` + `RuleEvalTaskFactory`; `DwellEpochRegistry` (zero-deps) owns per-line/tag dwell epochs so pool reject handlers and `BatchSignalEngine` resets avoid a `RecipeConfiguration`↔`RecipeRuleEvaluatorService` constructor cycle. Modulith SPI: `CommandProposalHook` (`recipe`→`command`, proposal CAS on `POST /api/commands?proposalId=`), `CommandOutcomeNotifier`→`AutoCommandCircuitBreaker` for terminal AUTO outcomes. REST `AccessRoute`: `/api/recipes/versions/{versionId}/rules` (`RECIPE_READ`/`RECIPE_WRITE`), `PUT /api/recipes/automation-policy/{siteId}/{lineId}` (`AUTOMATION_POLICY_WRITE`), batch `/api/batches/{batchId}/proposals`, `/rule-executions`, `GET|PUT /automation` (batch AUTO toggle + circuit re-arm), `POST .../proposals/{id}/reject`. Strict typed JSON AST (no SpEL/Groovy) supporting `VALUE`, `D1`, `D2`, `PHASE_ELAPSED_SEC`, `DELTA_FROM_SETPOINT`, operators `GT|GTE|LT|LTE|BETWEEN|OUTSIDE`, boolean `ALL`/`ANY`, continuous `dwell_seconds`, and `cooldown_seconds`. Supports both actuation modes alongside monitoring modes:
  * **`SHADOW` / `ALERT`:** Log-only evaluation (`SHADOW`) or log + SSE `BATCH_EVENT` (`ALERT`).
  * **`PROPOSE_COMMAND` (Human-in-the-Loop):** Deduplicated short-TTL `PENDING` proposal (partial unique index on `(batch_run_id, recipe_rule_id) WHERE status='PENDING'`) pushed via `BATCH_EVENT`; operator confirms via `WriteCommandModal` → `POST /api/commands` with `proposalId` atomic CAS (`ACCEPTED`/`MODIFIED_ACCEPTED`) and `origin_type='RECIPE_PROPOSED'`; scheduled sweeper (`app.scheduling.enabled`) marks elapsed proposals `EXPIRED`.
  * **`AUTO_COMMAND` (Bypass Human — Opt-In):** Executes via `CommandService.executeRecipeCommand` (`origin_type='RECIPE_AUTO'`, `requested_by='system:recipe:{code}:v{ver}:{ruleKey}'`) **only** when all five gates pass: (1) `APPROVED` immutable version with named owner + `ACTIVE` writable tag; (2) three-level fail-closed kill switches all `true` (`app.recipe.auto-command-enabled`, `line_automation_policy.auto_command_enabled`, `batch_run.auto_command_enabled` — any switch `false` deterministically downgrades to `PROPOSE_COMMAND` with outcome `DOWNGRADED_TO_PROPOSAL`); (3) `EdgeHealth == ONLINE`, fresh non-replay `GOOD` inputs, valid derivative window + `r2 >= minR2`; (4) no in-flight `VALIDATED_DISPATCHED` command on the target tag (`SKIPPED_IN_FLIGHT`), `|target - live| <= max_delta_per_command` (`BLOCKED_STEP_LIMIT`), hourly/batch rate caps, and consecutive-failure circuit breaker ($K=3$ consecutive failures flips `batch_run.auto_command_enabled = false` + `AUTO_CIRCUIT_OPEN` SSE alert); (5) standard `CommandService` bounds, `InterlockEvaluator`, `command_audit_logs`, MQTT dispatch, and Edge ACK.
  * Tests `SF-M63` (`RecipeRuleEngineIT` TC1 shadow dwell/cooldown zero side-effects, `RecipeProposalAndAutoCommandIT` TC2–TC4 proposal CAS/expiry/V17 immutability, kill-switch & rate caps, interlock + circuit breaker + re-arm; `RuleDwellAndCooldownTest`, `RecipeRuleCrudAndRbacIT`, AST unit tests).

* **Step M6.4 — Golden Batch Profiling & Multi-Source Feature Extraction (shipped):** Flyway `V18`; CLOSED `com.factory.central.batchai`; `/api/batch-ai/**`; lifecycle-driven + scheduled phase extraction; golden profiles + drift snapshot. Tests `SF-M64` (`SF-M64-01`..`04`).

* **Step M6.5 — AI-Assisted Batch Suggestions, Context Completeness Gate & Safety Pre-Filter (shipped):** Flyway `V19` (`ai_batch_suggestion`). `BatchSuggestionModelClient` via Spring `RestClient` + `JdkClientHttpRequestFactory` (zero new Maven deps); providers `LOCAL_OPENAI` (default, Ollama/vLLM) and `DEEPINFRA` (`https://api.deepinfra.com` host allowlist). Model selection strictly env-driven (`BATCHAI_ENABLED=false` default, `BATCHAI_LLM_PROVIDER`, `BATCHAI_LLM_BASE_URL`, `BATCHAI_LLM_API_KEY`, `BATCHAI_LLM_MODEL_ID`), with optional env passthrough in `docker-compose.dev.yml` / `docker-compose.cloud.yml` — **no** hardcoded model catalogues, Java model enums, or model-picker DB tables. Strict JSON Schema structured output, 15s read timeout, per-batch rate limit, circuit breaker (success recorded only after `BatchSuggestionOutputParser` validates JSON schema; `batch_run` active status + `current_phase_id` re-verified `FOR SHARE` before persist and before `POST /api/commands` CAS claim `aiSuggestionId` + optional `aiSuggestionActionIndex`); always executed outside `@Transactional`.
  * **4-Layer Grounded Context & Completeness Gate:** `BatchAiContextAssembler` orders static Layers 1–3 (`line_process_profile`, `tag_process_semantics`, `recipe_version`/`recipe_phase`) before volatile Layer 4 / live $d_1$/$d_2$ signals so repeated batch calls benefit from provider prefix caching; builds a PII-free technical prompt from those layers plus `batch_run.batch_context_jsonb`, live values/$d_1$/$d_2$/$R^2$, `BatchDriftSnapshot`, recent rule triggers/commands, and anonymized manual round readings (`tag_process_semantics` incl. `control_effects_jsonb` direction + dead-time; `recipe_phase` `phase_objective`, `failure_modes_jsonb`, `allowed_manipulated_tags[]`). If `line_process_profile` is missing or any tag in `allowed_manipulated_tags[]` lacks `tag_process_semantics` with `control_effects`, the assembler refuses to guess (`CONTEXT_INCOMPLETE`, listing exact missing metadata fields, or restricts output to diagnostic-only without setpoint actions).
  * **Deterministic Safety Pre-Filter:** Every AI-proposed action is dry-run validated against (1) current phase's `allowed_manipulated_tags[]`, (2) `RegistryLivenessService` `ACTIVE` + `writable == true`, (3) finite `dataType` + `[minValue, maxValue]`, (4) `EdgeHealth == ONLINE` and tag non-stale, and (5) `InterlockEvaluator` dry-run. Failures are stamped `BLOCKED_BY_GUARDRAIL` with exact failure codes and cannot be applied. Accepted actions open `WriteCommandModal` with `aiSuggestionId` + optional `aiSuggestionActionIndex` provenance (suggestion-level CAS (action-index disambiguated) when multiple `proposed_actions_jsonb[]` entries share a tag, e.g. TC2 `VALVE_101_POS`); dismissals record structured operator feedback (`NOT_APPLICABLE`, `ALREADY_HANDLED`, `INCORRECT_DIAGNOSIS`, `SAFETY_CONCERN`).
  * REST `POST /api/batch-ai/batches/{batchId}/suggestions`, `GET /api/batch-ai/batches/{batchId}/suggestions`, `POST /api/batch-ai/suggestions/{id}/dismiss`. Tests `SF-M65` 100% stubbed (no live WAN calls; incomplete context gate, out-of-phase/hallucinated tag/bounds/interlock blocking, provider timeout `503` without corrupting batch state, HikariCP non-transactional HTTP check, end-to-end suggestion → `command_audit_logs` provenance).

* **Step M6.6 — Next.js Console UI: Process Context, Recipe Builder, Batch Cockpit & AI Drawer (shipped):** `(console)/recipes` (site/line **Process Context** tab for `line_process_profile` and `tag_process_semantics` `DIRECT`/`INVERSE` causal mapping + JSON/CSV import; versioned recipe/phase editor with `allowed_manipulated_tags` and `failure_modes`; structured `VALUE`/`D1`/`D2` rule builder supporting `SHADOW`/`ALERT`/`PROPOSE_COMMAND`/`AUTO_COMMAND`, deadband warnings, admin approval). `(console)/batches` (start batch with `batch_context` form, phase stepper, live $dx/dt$ & $d^2x/dt^2$ strip with `warming-up`/`stale`/`replay` badges, golden-batch p10–p90 envelope chart with rule markers, prominent Line & Batch `AUTO_COMMAND` kill switches, pending proposals panel, and AI Batch Assistant drawer displaying cited evidence, guardrail status badges, read-only `modelId` as audit context — **no** operator-facing LLM/cost-tier dropdown — "Review & Apply" handing off to `WriteCommandModal` with `aiSuggestionId` + optional `aiSuggestionActionIndex` on `POST /api/commands` (same suggestion-level CAS (action-index disambiguated) as M6.5), and structured "Dismiss"). `/audit` adds optional provenance badge/filter (`Operator` | `Recipe Proposed` | `Recipe Auto` | `AI-Assisted`) without breaking M1.8 filters. Tests `SF-M66`.

* **Step M6.7 — Shadow Backtesting, Observability, Playbook & Sign-Off (shipped):** `TelemetryWindowReadPort.readSamplesOrderedByTime` + transactional load then out-of-transaction `RecipeBacktestReplayer` (`POST /api/recipes/versions/{id}/backtest?batchRunId=...`, forced `SHADOW`, zero MQTT/SSE/commands/logs/metrics side-effects). `RecipeMetrics` / `BatchAiMetrics` → Actuator (`recipe_derivative_window_resets_total`, `recipe_rule_triggers_total`, `recipe_auto_circuit_trips_total`, `batchai_suggestions_total`, `batchai_suggestion_disposition_total`, `batchai_inference_duration_seconds`; **lazy** first emission — no dummy tag pre-seed) via host `curl http://127.0.0.1:8080/actuator/prometheus` or Compose `docker compose exec central-backend curl -sf http://127.0.0.1:8080/actuator/prometheus`) + `smart-factory-m67` alerts in `infra/monitoring/alerts.yml`. `RECIPE_AND_BATCH_AI_PLAYBOOK.md` + `SF-M67` Failsafe ITs (`mvn verify` from `central-backend/`, tag groups `SF-M62,SF-M63,SF-M65,SF-M45-03,SF-M67`; isolated Prosys gate `mvn test-compile failsafe:integration-test failsafe:verify -Dgroups=SF-M67-PROSYS`). `SF-M67-PROSYS` = live Prosys OPC UA (`opc.tcp://localhost:53530/OPCUA/SimulationServer`) Milo read → HTTP ingest → shadow rule exec logs → complete batch → read-only backtest (`effectiveExecutionMode=SHADOW`, append-only log count unchanged); CI `Assumptions` skip does not close sign-off. Milestone sign-off recorded: `RecipeAndBatchAiSignOffSmokeIT#liveProsysTcpAndOpcRead` **1/1** against live Prosys (Failsafe `central-backend/target/failsafe-reports/TEST-com.factory.central.recipe.RecipeAndBatchAiSignOffSmokeIT.xml`, `tests="1"` `failures="0"`); full `SF-M67` grouped verify **27/27** (incl. `deterministicSignOffBacktestAndPrometheus` `SF-M67-04`).

* **Step M6.8 — Commissioning UX polish (shipped):** `GET /api/recipes/demo/status` + `POST /api/recipes/demo/seed` gated `app.recipe.demo-seed-enabled` (`APP_RECIPE_DEMO_SEED_ENABLED`, default `false`; dev compose `true`); seed route `RECIPE_APPROVE` only; idempotent `COMMISSIONING` preset from line-active registry tags (`ON CONFLICT` + `FOR UPDATE`); seeds `SHADOW`/`ALERT`/`PROPOSE_COMMAND` only — never arms `auto_command_enabled`. Console: create-recipe modal, predicate builder, demo seed button, batch MV pills (`EDGE_STATUS` offline), AI prompt chips, maker-checker approve copy. Tests `SF-M68`.

* **Step M6.9 — Simplify auto-triggered rule writes (shipped):** UX/orchestration only; no Flyway. `recipe` + named dep `command :: audit-read` (`RecipeCommandAuditReadPort`: batched `commandId` status + `findAckedRecipeRuleIds` for promotion proof / `priorApprovedWriteAvailable`). Routes: `POST /api/recipes/quick-rules` (`RECIPE_WRITE`), `POST /api/recipes/versions/{versionId}/rules/{ruleId}/promote`, `GET /api/batches/{batchId}/automation-readiness`; `GET /api/batches/{batchId}/rule-executions` adds nullable `commandStatus` + `commandRejectionReason`. QUICK recipe (`code=QUICK`, `description=system:quick-rules`) wrapper; promote ladder (backtest or prior ACKED proof, clone-on-approve). Console: plain-language labels, sentence builder, `RuleOutcomeList`, single Auto-Control + readiness blockers, Quick Rule panel (hidden from multi-stage selector; batch picker **Quick Rules**). Tests `SF-M69`.

* **Explicitly out of M6 (future / separate):** `pgvector` / unstructured OEM manual & P&ID RAG retrieval, edge-side autonomous PLC rule execution, AI direct actuation bypassing human confirmation, parallel multi-batch execution on the same `(site_id, line_id)`, runtime admin LLM model-switcher UI/table (deferred post-M6 unless multi-tier SaaS switching is needed).

### Milestone 7: Configurable SCADA HMI Screens

* **Scope & Guardrails:** Central-backend only (`com.factory.central.hmi` CLOSED; deps `registry`/`access` only). Versioned `hmi_screen` + `hmi_screen_version` (DRAFT/PUBLISHED/ARCHIVED, UUIDv7 in Java, JDBC). Strict sealed JSON widget AST (nine types incl. `WRITE_FIELD`; no scripting); publish re-validates `RegistryLivenessService` + writable tags for `OPEN_WRITE_MODAL` and `WRITE_FIELD`. Widget clicks are metadata only — **no** `CommandService`/MQTT/edge writes. Background images in existing MinIO bucket (`hmi/` prefix); object I/O outside `@Transactional`. `HmiScopeCleanup` SPI for registry DRAFT scope delete (not a retention blocker). Tests `SF-M71`.

* **Step M7.1 — HMI Graphics Backend (shipped):** Flyway `V21` (`hmi_screen`, `hmi_screen_version`, partial uniques for one default per line + one PUBLISHED/DRAFT per screen, `PUBLISHED` immutability trigger + scope-delete GUC). REST `/api/hmi/**`; `HMI_READ`/`HMI_WRITE`/`HMI_PUBLISH`. Runtime `GET /api/hmi/runtime` returns PUBLISHED version + tag metadata (no live samples in M7.1).
* **Step M7.2 — Console HMI Runtime + Studio (shipped):** `(console)/hmi` runtime + `/hmi/studio` pointer editor (viewport marquee multi-select, optional `groupId` on widgets for studio group/ungroup + joint drag, layers, toolbar, inspector M7.1 parity, undo, conflict gates); studio **Symbols** palette = `SYMBOL` primitives (`symbolKey` `TRIANGLE`|`RECTANGLE`|`CIRCLE`; `strokeWidth` 1–24, `rotationDeg` ±180; `TRIANGLE` + optional `triangleVerts` norm corners, canvas vertex handles) + `PIPE` (`arrows`, `strokeWidth`, `rotationDeg`, optional `flowTagCode` live-flow stroke); `STATIC_TEXT_BOX` optional `fontSizePx` 12–48 (default 14); legacy equipment symbol keys coerced on draft load only; draft fork from published or blank when no draft exists; **delete draft**; on **ARCHIVED** chip: **Publish** → `POST …/republish` (disabled if a draft exists); **Draft from this version** (`POST …/fork`) + **delete archived** (no **New draft from published** while inspecting archived); rename + delete screen. Dev proxy `/api/hmi/:path*`; consumes M7.1 `/api/hmi/**` + existing `/api/telemetry/*`, `/api/stream/telemetry` (single hub). Sealed widget `click` AST (studio inspector): `NONE`; `NAVIGATE_SCREEN` → runtime `?screen=`; `OPEN_WRITE_MODAL` → `WriteCommandModal` → `POST /api/commands`; runtime `WRITE_FIELD` → confirm toast → same `POST /api/commands` (only governed write paths); `OPEN_TAG_TREND` → shared `TelemetryTrendSheet` on `GET /api/telemetry/history` + `/history/stats` (same chart/KPI/table as Live console row trend; live row from stream, else published runtime tag meta). No MQTT/topic changes. Tests `SF-M72`; browser sign-off `web-frontend/scripts/browser-check-m72-studio-signoff.mjs`.